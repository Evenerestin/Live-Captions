import type { TranscriptCue } from "./timeline";

/** Reading speed for subtitles, a little slower than the usual 17 to 20 characters per second. */
const CHARS_PER_SECOND = 15;
const MIN_READING = 1.5;
const MAX_READING = 7;
/** Captions older than this on arrival are history, such as those a late joiner receives. */
const STALE = 15;
const MAX_LINES = 2;

type Entry = { cue: TranscriptCue; shownAt: number | undefined; revisedAt: number };

/**
 * Decides which captions are on screen at a given playback time. All times are seconds on the media
 * clock.
 *
 * A caption appears when its speech starts, or on arrival if that is later, and stays until the
 * speech ends and there has been time to read it. The second part matters for translations: they
 * arrive after the speech they belong to has ended.
 */
export class CaptionScheduler {
	readonly #entries = new Map<number, Entry>();
	readonly #minReading: number;

	/** @param minReading shortest time on screen, in seconds */
	constructor(minReading = MIN_READING) {
		this.#minReading = minReading;
	}

	add(cue: TranscriptCue, now: number): void {
		if (now - cue.end > STALE) return;
		const existing = this.#entries.get(cue.id);
		if (existing) {
			if (existing.cue.final) return;
			existing.cue = cue;
			existing.revisedAt = now;
		} else {
			this.#entries.set(cue.id, { cue, shownAt: undefined, revisedAt: now });
		}
	}

	/** Lines to show now, oldest first. Call it with increasing times. */
	visible(now: number): string[] {
		const lines: string[] = [];
		for (const [id, entry] of this.#entries) {
			if (now < entry.cue.start) continue;
			entry.shownAt ??= now;
			if (now >= hideAt(entry, this.#minReading)) this.#entries.delete(id);
			else lines.push(entry.cue.text);
		}
		return lines.slice(-MAX_LINES);
	}

	clear(): void {
		this.#entries.clear();
	}
}

function hideAt({ cue, shownAt = 0, revisedAt }: Entry, minReading: number): number {
	const reading = Math.min(MAX_READING, Math.max(minReading, cue.text.length / CHARS_PER_SECOND));
	return Math.max(cue.end, shownAt + reading, revisedAt + MIN_READING);
}
