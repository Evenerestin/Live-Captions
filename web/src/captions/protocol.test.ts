import { describe, expect, it } from "vitest";
import { encodeAudio, parseServerMessage, startMessage } from "./protocol";

describe("startMessage", () => {
	it("carries the language and the speaker's notes", () => {
		expect(JSON.parse(startMessage("pl", "MoQ: a protocol"))).toEqual({
			type: "start",
			sampleRate: 16_000,
			channels: 1,
			language: "pl",
			notes: "MoQ: a protocol",
		});
	});
});

describe("encodeAudio", () => {
	it("writes the sample position and clamped little-endian PCM", () => {
		const view = new DataView(encodeAudio(48_000, Float32Array.of(0, 1, -2)));
		expect(view.byteLength).toBe(14);
		expect(view.getBigInt64(0, true)).toBe(48_000n);
		expect([8, 10, 12].map((at) => view.getInt16(at, true))).toEqual([0, 32767, -32767]);
	});
});

describe("parseServerMessage", () => {
	const caption = { type: "caption", id: 1, kind: "english", start: 0, end: 900, text: "Hello", final: true };

	it("accepts captions and errors", () => {
		expect(parseServerMessage(JSON.stringify(caption))).toEqual(caption);
		const sound = { ...caption, kind: "sound", text: "[applause]" };
		expect(parseServerMessage(JSON.stringify(sound))).toEqual(sound);
		expect(parseServerMessage('{"type":"error","code":"busy","message":"Full"}')).toEqual({
			type: "error",
			code: "busy",
			message: "Full",
		});
	});

	it.each([
		"",
		"null",
		"[]",
		'{"type":"other"}',
		JSON.stringify({ ...caption, id: "1" }),
		JSON.stringify({ ...caption, kind: "klingon" }),
		JSON.stringify({ ...caption, text: undefined }),
	])("rejects %s", (json) => {
		expect(parseServerMessage(json)).toBeUndefined();
	});
});
