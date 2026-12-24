import { describe, expect, it } from "vitest";
import type { Caption } from "./protocol";
import { CaptionTimeline } from "./timeline";

const caption = (id: number, start: number, final = true): Caption => ({
	id,
	kind: "english",
	start,
	end: start + 1000,
	text: `caption ${id}`,
	final,
});

describe("CaptionTimeline", () => {
	it("moves captions onto the media clock", () => {
		const placed = new CaptionTimeline(5000).place(caption(0, 1500));
		expect(placed?.cue).toMatchObject({ start: 6.5, end: 7.5 });
	});

	it("puts revisions of one utterance in one group", () => {
		const timeline = new CaptionTimeline(0);
		expect(timeline.place(caption(0, 0, false))?.newGroup).toBe(true);
		expect(timeline.place(caption(0, 0))?.newGroup).toBe(false);
		expect(timeline.place(caption(1, 2000))?.newGroup).toBe(true);
	});

	it("skips a caption overtaken by a later one", () => {
		const timeline = new CaptionTimeline(0);
		timeline.place(caption(2, 4000));
		expect(timeline.place(caption(1, 2000))).toBeUndefined();
	});

	it("keeps ids unique across reconnects", () => {
		const first = new CaptionTimeline(0);
		first.place(caption(0, 0));
		first.place(caption(1, 2000));
		const second = new CaptionTimeline(10_000, first.nextId);
		expect(second.place(caption(0, 0))?.cue.id).toBe(2);
	});
});
