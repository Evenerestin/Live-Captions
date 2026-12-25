/** Messages exchanged with the backend over `/ws/audio`. */
export const SAMPLE_RATE = 16_000;

export type Caption = {
	id: number;
	/** `source` is the recognized speech. Viewers see `english` and `sound`, such as "[applause]". */
	kind: "source" | "english" | "sound";
	/** Milliseconds from sample 0. */
	start: number;
	end: number;
	text: string;
	final: boolean;
};

export type ServerMessage = ({ type: "caption" } & Caption) | { type: "error"; code: string; message: string };

/** @param notes the speaker's names and terms, used to spell them right in the captions */
export function startMessage(language: string, notes: string): string {
	return JSON.stringify({ type: "start", sampleRate: SAMPLE_RATE, channels: 1, language, notes });
}

export const STOP_MESSAGE = JSON.stringify({ type: "stop" });

/** int64 position of the first sample, then 16-bit PCM, all little-endian. */
export function encodeAudio(firstSample: number, samples: Float32Array): ArrayBuffer {
	const message = new ArrayBuffer(8 + samples.length * 2);
	const view = new DataView(message);
	view.setBigInt64(0, BigInt(firstSample), true);
	samples.forEach((sample, i) => {
		view.setInt16(8 + i * 2, Math.round(Math.max(-1, Math.min(1, sample)) * 32767), true);
	});
	return message;
}

export function parseServerMessage(json: string): ServerMessage | undefined {
	let value: unknown;
	try {
		value = JSON.parse(json);
	} catch {
		return undefined;
	}
	if (typeof value !== "object" || value === null) return undefined;
	const message = value as Record<string, unknown>;
	if (message.type === "error") {
		return { type: "error", code: String(message.code), message: String(message.message) };
	}
	const valid =
		message.type === "caption" &&
		Number.isInteger(message.id) &&
		(message.kind === "source" || message.kind === "english" || message.kind === "sound") &&
		typeof message.start === "number" &&
		typeof message.end === "number" &&
		typeof message.text === "string" &&
		typeof message.final === "boolean";
	return valid ? (message as unknown as ServerMessage) : undefined;
}
