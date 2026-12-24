/**
 * Streaming sample rate converter: a windowed-sinc low-pass evaluated at each output position.
 * Dropping samples without the filter would fold high frequencies back into the speech band.
 */
export class Resampler {
	/** Zero crossings of the sinc on each side of the centre. */
	static readonly #LOBES = 16;

	readonly #step: number;
	readonly #cutoff: number;
	readonly #radius: number;
	/** Input still needed by future outputs, preceded by silence at the start of the stream. */
	#history: Float32Array;
	/** Position in `#history` of the next output sample. */
	#position: number;

	constructor(inputRate: number, outputRate: number) {
		this.#step = inputRate / outputRate;
		// Relative to the input's Nyquist frequency. The margin leaves room for the filter's slope.
		this.#cutoff = this.#step > 1 ? 0.94 / this.#step : 1;
		this.#radius = Math.ceil(Resampler.#LOBES / this.#cutoff);
		this.#history = new Float32Array(this.#radius);
		this.#position = this.#radius;
	}

	/** Output lags the input by the filter's radius; the missing tail arrives with the next block. */
	process(input: Float32Array): Float32Array {
		const buffer = new Float32Array(this.#history.length + input.length);
		buffer.set(this.#history);
		buffer.set(input, this.#history.length);

		const output: number[] = [];
		let position = this.#position;
		for (; position + this.#radius < buffer.length; position += this.#step) {
			output.push(this.#interpolate(buffer, position));
		}

		const keepFrom = Math.max(0, Math.floor(position) - this.#radius);
		this.#history = buffer.slice(keepFrom);
		this.#position = position - keepFrom;
		return Float32Array.from(output);
	}

	#interpolate(buffer: Float32Array, position: number): number {
		const first = Math.max(0, Math.ceil(position - this.#radius));
		const last = Math.floor(position + this.#radius);
		let sum = 0;
		let weights = 0;
		for (let i = first; i <= last; i++) {
			const distance = i - position;
			const x = Math.PI * distance * this.#cutoff;
			const sinc = x === 0 ? 1 : Math.sin(x) / x;
			const window = 0.5 + 0.5 * Math.cos((Math.PI * distance) / this.#radius);
			const weight = sinc * window;
			sum += (buffer[i] ?? 0) * weight;
			weights += weight;
		}
		return sum / weights;
	}
}
