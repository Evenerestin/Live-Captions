import { describe, expect, it } from "vitest";
import { parseSettings } from "./settings";

const DEFAULTS = {
	size: "medium",
	colors: "white-on-black",
	background: "translucent",
	position: "bottom",
	sounds: "on",
};

describe("parseSettings", () => {
	it("restores what was saved", () => {
		const saved = { ...DEFAULTS, size: "xlarge", sounds: "off" };
		expect(parseSettings(JSON.stringify(saved))).toEqual(saved);
	});

	it.each([null, "", "null", "7", "{broken", '{"size":"huge","colors":3}'])("falls back to defaults for %s", (json) => {
		expect(parseSettings(json)).toEqual(DEFAULTS);
	});
});
