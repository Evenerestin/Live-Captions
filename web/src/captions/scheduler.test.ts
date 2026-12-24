import { describe, expect, it } from "vitest";
import { CaptionScheduler } from "./scheduler";
import type { TranscriptCue } from "./timeline";

const cue = (id: number, start: number, end: number, text = `caption ${id}`, final = true): TranscriptCue => ({
	id,
	start,
	end,
	text,
	final,
	lang: "en",
});

describe("CaptionScheduler", () => {
	it("shows an early caption exactly while its speech plays", () => {
		const scheduler = new CaptionScheduler();
		scheduler.add(cue(0, 10, 14), 8);
		expect(scheduler.visible(9.9)).toEqual([]);
		expect(scheduler.visible(10)).toEqual(["caption 0"]);
		expect(scheduler.visible(13.9)).toEqual(["caption 0"]);
		expect(scheduler.visible(14)).toEqual([]);
	});

	it("leaves time to read a caption that arrives as its speech ends", () => {
		const scheduler = new CaptionScheduler();
		scheduler.add(cue(0, 10, 14, "x".repeat(60)), 13.9);
		expect(scheduler.visible(13.9)).toHaveLength(1);
		expect(scheduler.visible(17.8)).toHaveLength(1);
		expect(scheduler.visible(18)).toEqual([]);
	});

	it("still shows a caption that arrives after its speech has ended", () => {
		const scheduler = new CaptionScheduler();
		scheduler.add(cue(0, 10, 14), 17);
		expect(scheduler.visible(17)).toEqual(["caption 0"]);
	});

	it("replaces the text when the same caption is revised", () => {
		const scheduler = new CaptionScheduler();
		scheduler.add(cue(0, 10, 11, "Hello", false), 11);
		expect(scheduler.visible(11)).toEqual(["Hello"]);
		scheduler.add(cue(0, 10, 12, "Hello world", true), 12);
		expect(scheduler.visible(12)).toEqual(["Hello world"]);
		expect(scheduler.visible(13.4)).toEqual(["Hello world"]);
		expect(scheduler.visible(13.6)).toEqual([]);
	});

	it("ignores changes after the final revision", () => {
		const scheduler = new CaptionScheduler();
		scheduler.add(cue(0, 10, 12, "final"), 10);
		scheduler.add(cue(0, 10, 12, "changed", false), 11);
		expect(scheduler.visible(11)).toEqual(["final"]);
	});

	it("shows at most the two newest captions", () => {
		const scheduler = new CaptionScheduler();
		for (const id of [0, 1, 2]) scheduler.add(cue(id, 10 + id, 20), 12);
		expect(scheduler.visible(13)).toEqual(["caption 1", "caption 2"]);
	});

	it("skips history when joining late", () => {
		const scheduler = new CaptionScheduler();
		scheduler.add(cue(0, 10, 12), 60);
		expect(scheduler.visible(60)).toEqual([]);
	});
});
