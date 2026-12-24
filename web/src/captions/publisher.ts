import * as Publish from "@moq/publish";
import { CAPTION_TRACK } from "../config";
import type { Caption } from "./protocol";
import { CaptionTimeline } from "./timeline";

const { Legacy } = Publish.Hang.Container;

/**
 * How late a caption may arrive and still be shown. Captions exist only after a sentence has been
 * spoken and translated, and players drop anything later than this (their default is 3 s).
 */
const MAX_LATENESS_MS = 10_000;

/** Publishes captions as a text rendition next to the video, on the same media clock. */
export class CaptionPublisher {
	readonly #scope = new Publish.Signals.Effect();
	#producer: InstanceType<typeof Legacy.Producer> | undefined;
	#timeline: CaptionTimeline | undefined;

	constructor(broadcast: Publish.Broadcast) {
		const rendition = broadcast.text(CAPTION_TRACK);
		rendition.config.set({
			format: "transcript",
			role: "caption",
			lang: "en",
			label: "English",
			container: { kind: "legacy" },
			delay: Publish.Hang.Catalog.u53(MAX_LATENESS_MS),
		});
		this.#scope.run((effect) => {
			const track = effect.get(rendition.track);
			this.#producer = track && new Legacy.Producer(track, new Legacy.Format("data"));
		});
	}

	/** @param sampleZeroMs media time of the caption session's first audio sample */
	startSession(sampleZeroMs: number): void {
		this.#timeline = new CaptionTimeline(sampleZeroMs, this.#timeline?.nextId);
	}

	publish(caption: Caption): void {
		const placed = this.#timeline?.place(caption);
		if (!placed || !this.#producer) return;
		const { cue, newGroup } = placed;
		const payload = new TextEncoder().encode(JSON.stringify(cue));
		this.#producer.encode(payload, Publish.Clock.Duration.secs(cue.start), newGroup);
	}

	close(): void {
		this.#scope.close();
	}
}
