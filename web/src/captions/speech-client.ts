import { Resampler } from "../audio/resampler";
import { type Caption, encodeAudio, parseServerMessage, SAMPLE_RATE, STOP_MESSAGE, startMessage } from "./protocol";

const FRAME_SAMPLES = SAMPLE_RATE / 10;
/** Unsent audio beyond this is dropped; the backend sees a gap and keeps correct times. */
const MAX_BUFFERED_BYTES = 10 * SAMPLE_RATE * 2;

export type SpeechClientEvents = {
	/** @param sampleZero media time of the session's first sample, in milliseconds */
	open(sampleZero: number): void;
	caption(caption: Caption): void;
	error(message: string): void;
	close(): void;
};

/** One captioning session: resamples microphone audio, streams it to the backend, reports captions. */
export class SpeechClient {
	readonly #socket: WebSocket;
	readonly #events: SpeechClientEvents;
	#resampler: Resampler | undefined;
	#inputRate = 0;
	#pending = new Float32Array(0);
	#sent = 0;
	#sampleZero: number | undefined;

	constructor(url: string, language: string, notes: string, events: SpeechClientEvents) {
		this.#events = events;
		this.#socket = new WebSocket(url);
		this.#socket.addEventListener("open", () => this.#socket.send(startMessage(language, notes)));
		this.#socket.addEventListener("message", ({ data }) => {
			const message = typeof data === "string" ? parseServerMessage(data) : undefined;
			if (message?.type === "caption") events.caption(message);
			else if (message?.type === "error") events.error(message.message);
		});
		this.#socket.addEventListener("close", () => events.close());
	}

	/** @param timestampMs media time of the first sample */
	push(channels: readonly Float32Array[], inputRate: number, timestampMs: number): void {
		if (this.#socket.readyState !== WebSocket.OPEN || !channels[0]) return;
		if (this.#sampleZero === undefined) {
			this.#sampleZero = timestampMs;
			this.#events.open(timestampMs);
		}
		if (!this.#resampler || this.#inputRate !== inputRate) {
			this.#resampler = new Resampler(inputRate, SAMPLE_RATE);
			this.#inputRate = inputRate;
		}

		// Capture that stalled or skipped shows up as a jump in media time. Skip the same amount.
		const position = this.#sent + this.#pending.length;
		const expected = Math.round(((timestampMs - this.#sampleZero) * SAMPLE_RATE) / 1000);
		if (expected - position > SAMPLE_RATE / 4) {
			this.#pending = new Float32Array(0);
			this.#sent = expected;
		}

		this.#append(this.#resampler.process(mixDown(channels)));
	}

	/** Lets the backend finish the last sentence; it then closes the connection. */
	stop(): void {
		if (this.#socket.readyState === WebSocket.OPEN) this.#socket.send(STOP_MESSAGE);
		else this.#socket.close();
	}

	#append(samples: Float32Array): void {
		const buffer = new Float32Array(this.#pending.length + samples.length);
		buffer.set(this.#pending);
		buffer.set(samples, this.#pending.length);
		let at = 0;
		for (; at + FRAME_SAMPLES <= buffer.length; at += FRAME_SAMPLES) {
			if (this.#socket.bufferedAmount < MAX_BUFFERED_BYTES) {
				this.#socket.send(encodeAudio(this.#sent, buffer.subarray(at, at + FRAME_SAMPLES)));
			} else {
				console.warn("Backend is not keeping up, dropping 100 ms of audio");
			}
			this.#sent += FRAME_SAMPLES;
		}
		this.#pending = buffer.slice(at);
	}
}

function mixDown(channels: readonly Float32Array[]): Float32Array {
	const [first, ...rest] = channels;
	if (!first) return new Float32Array(0);
	if (rest.length === 0) return first;
	return first.map((sample, i) => rest.reduce((sum, channel) => sum + (channel[i] ?? 0), sample) / channels.length);
}
