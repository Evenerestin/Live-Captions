import { describe, expect, it } from "vitest";
import { Resampler } from "./resampler";

const sine = (hz: number, rate: number, seconds: number) =>
	Float32Array.from({ length: rate * seconds }, (_, i) => Math.sin((2 * Math.PI * hz * i) / rate));

function run(input: Float32Array, rate: number, block: number): Float32Array {
	const resampler = new Resampler(rate, 16_000);
	const out: number[] = [];
	for (let i = 0; i < input.length; i += block) out.push(...resampler.process(input.subarray(i, i + block)));
	return Float32Array.from(out);
}

const rms = (samples: Float32Array) => Math.sqrt(samples.reduce((sum, x) => sum + x * x, 0) / samples.length);

describe("Resampler", () => {
	it.each([48_000, 44_100, 16_000])("converts %i Hz to the expected length", (rate) => {
		const output = run(sine(440, rate, 1), rate, 480);
		expect(output.length).toBeGreaterThan(16_000 - 40);
		expect(output.length).toBeLessThanOrEqual(16_000);
	});

	it("gives the same result however the input is split", () => {
		const input = sine(440, 44_100, 0.5);
		const whole = run(input, 44_100, input.length);
		const blocks = run(input, 44_100, 128);
		expect(blocks.length).toBe(whole.length);
		blocks.forEach((x, i) => expect(x).toBeCloseTo(whole[i]!, 5));
	});

	it("keeps speech frequencies in phase and at level", () => {
		const output = run(sine(1000, 48_000, 0.5), 48_000, 480);
		const expected = sine(1000, 16_000, 0.5);
		output.subarray(100).forEach((x, i) => expect(x).toBeCloseTo(expected[i + 100]!, 2));
	});

	it("removes frequencies that would alias", () => {
		const output = run(sine(12_000, 48_000, 0.5), 48_000, 480);
		expect(rms(output.subarray(200))).toBeLessThan(0.01);
	});
});
