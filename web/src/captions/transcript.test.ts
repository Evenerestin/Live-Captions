import { describe, expect, it } from "vitest";
import type { TranscriptCue } from "./timeline";
import { formatLine, TranscriptLog } from "./transcript";

const cue = (id: number, start: number, final = true): TranscriptCue => ({
	id,
	start,
	end: start + 1,
	text: `line ${id}`,
	final,
	lang: "en",
});

describe("TranscriptLog", () => {
	it("hands out a line once, when playback reaches it", () => {
		const log = new TranscriptLog();
		log.add("speech", cue(0, 5));
		expect(log.reached(4)).toEqual([]);
		expect(log.reached(6)).toEqual([{ kind: "speech", text: "line 0", age: 1 }]);
		expect(log.reached(7)).toEqual([]);
	});

	it("waits for the final revision and ignores repeats", () => {
		const log = new TranscriptLog();
		log.add("speech", cue(0, 1, false));
		expect(log.reached(2)).toEqual([]);
		log.add("speech", cue(0, 1));
		log.add("speech", cue(0, 1));
		expect(log.reached(3)).toHaveLength(1);
	});

	it("merges speech and sounds by time", () => {
		const log = new TranscriptLog();
		log.add("speech", cue(0, 3));
		log.add("sound", cue(0, 2));
		expect(log.reached(5).map((line) => line.kind)).toEqual(["sound", "speech"]);
	});

	it("accepts a new broadcast that counts from zero", () => {
		const log = new TranscriptLog();
		log.add("speech", cue(4, 1));
		log.reset("speech");
		log.add("speech", cue(0, 2));
		expect(log.reached(3)).toHaveLength(2);
	});
});

it("formats a line for the text file", () => {
	expect(formatLine(new Date(2026, 11, 24, 9, 5, 7), "[applause]")).toBe("09:05:07  [applause]");
});
