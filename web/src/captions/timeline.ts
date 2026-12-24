import type { Caption } from "./protocol";

/** One revision in the `transcript` format of the MoQ catalog. Times are seconds on the media clock. */
export type TranscriptCue = { id: number; start: number; end: number; text: string; final: boolean; lang: "en" };

/**
 * Moves captions from session time onto the media clock and keeps the track well-formed: each
 * utterance is one MoQ group, and groups must start in increasing order.
 */
export class CaptionTimeline {
	readonly #offsetMs: number;
	#sessionBase: number;
	#lastId = -1;
	#lastStart = Number.NEGATIVE_INFINITY;

	/**
	 * @param offsetMs media time of sample 0
	 * @param firstId id for the session's first utterance, since a reconnect restarts numbering at 0
	 */
	constructor(offsetMs: number, firstId = 0) {
		this.#offsetMs = offsetMs;
		this.#sessionBase = firstId;
	}

	/** The id a following session should start from. */
	get nextId(): number {
		return Math.max(this.#lastId + 1, this.#sessionBase);
	}

	/** Returns undefined for a caption that arrived after a later one was already published. */
	place(caption: Caption): { cue: TranscriptCue; newGroup: boolean } | undefined {
		const id = this.#sessionBase + caption.id;
		const start = this.#offsetMs + caption.start;
		if (id < this.#lastId || (id > this.#lastId && start <= this.#lastStart)) return undefined;
		const newGroup = id !== this.#lastId;
		this.#lastId = id;
		this.#lastStart = start;
		return {
			cue: {
				id,
				start: start / 1000,
				end: (this.#offsetMs + caption.end) / 1000,
				text: caption.text,
				final: caption.final,
				lang: "en",
			},
			newGroup,
		};
	}
}
