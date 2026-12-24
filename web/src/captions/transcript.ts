import type { TranscriptCue } from "./timeline";

export type LineKind = "speech" | "sound";

export type TranscriptLine = {
	kind: LineKind;
	text: string;
	/** Seconds before now that the line started, on the viewer's screen. */
	age: number;
};

/** Collects finished captions and hands each out once, when playback reaches it. */
export class TranscriptLog {
	readonly #waiting: { kind: LineKind; cue: TranscriptCue }[] = [];
	readonly #lastId: Record<LineKind, number> = { speech: -1, sound: -1 };

	add(kind: LineKind, cue: TranscriptCue): void {
		// Ids only grow within a broadcast; a resubscription may deliver the newest ones again.
		if (!cue.final || cue.id <= this.#lastId[kind]) return;
		this.#lastId[kind] = cue.id;
		this.#waiting.push({ kind, cue });
		this.#waiting.sort((a, b) => a.cue.start - b.cue.start);
	}

	/** @param now playback time in seconds on the media clock */
	reached(now: number): TranscriptLine[] {
		const count = this.#waiting.findIndex(({ cue }) => cue.start > now);
		const ready = this.#waiting.splice(0, count === -1 ? this.#waiting.length : count);
		return ready.map(({ kind, cue }) => ({ kind, text: cue.text, age: now - cue.start }));
	}

	/** Call when the broadcast ends: the next one numbers its captions from zero again. */
	reset(kind: LineKind): void {
		this.#lastId[kind] = -1;
	}
}

/** One line of the downloadable text file. */
export function formatLine(time: Date, text: string): string {
	return `${formatTime(time)}  ${text}`;
}

export function formatTime(time: Date): string {
	return [time.getHours(), time.getMinutes(), time.getSeconds()].map((part) => String(part).padStart(2, "0")).join(":");
}
