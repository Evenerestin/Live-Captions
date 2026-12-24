import * as Watch from "@moq/watch";
import { CAPTION_TRACK, SOUND_TRACK } from "../config";
import { subscribeToCaptions } from "./feed";
import { CaptionScheduler } from "./scheduler";
import { TranscriptLog, type TranscriptLine } from "./transcript";

/** "[applause]" is quick to read but easy to miss, so it stays longer than its length suggests. */
const MIN_SOUND_READING = 3;
/** Shown while the viewer adjusts the captions and nobody is speaking. */
const SAMPLE = "This is how captions will look.";

export type OverlayOptions = {
	captions: Watch.Signals.Getter<boolean>;
	sounds: Watch.Signals.Getter<boolean>;
	/** Whether to show a sample when there is nothing else to show. */
	sample: Watch.Signals.Getter<boolean>;
	/** Called for every finished line once playback reaches it, even with captions off. */
	onLine(line: TranscriptLine): void;
};

/**
 * Draws speech and sound captions over the video, on the player's clock.
 *
 * The library's own renderer hides a caption the moment its speech ends, which makes a translation
 * that arrives around that time flash by. See docs/DECISIONS.md.
 */
export class CaptionOverlay {
	readonly #scope = new Watch.Signals.Effect();

	constructor(player: Watch.Player, container: HTMLElement, options: OverlayOptions) {
		const speech = new CaptionScheduler();
		const sounds = new CaptionScheduler(MIN_SOUND_READING);
		const log = new TranscriptLog();

		for (const [track, scheduler, kind] of [
			[CAPTION_TRACK, speech, "speech"],
			[SOUND_TRACK, sounds, "sound"],
		] as const) {
			subscribeToCaptions(
				this.#scope,
				player,
				track,
				(cue) => {
					scheduler.add(cue, player.sync.now()?.asSecs() ?? cue.start);
					log.add(kind, cue);
				},
				() => {
					scheduler.clear();
					log.reset(kind);
				},
			);
		}

		this.#scope.run((effect) => {
			const draw = () => {
				const now = player.sync.now()?.asSecs();
				let lines: string[] = [];
				if (now !== undefined) {
					// Read both even when hidden, so that switching them on does not replay old lines.
					const heard = sounds.visible(now);
					const spoken = speech.visible(now);
					lines = [...(options.sounds.peek() ? heard : []), ...spoken];
					for (const line of log.reached(now)) {
						if (line.kind === "speech" || options.sounds.peek()) options.onLine(line);
					}
				}
				if (!options.captions.peek()) lines = [];
				else if (lines.length === 0 && options.sample.peek()) lines = [SAMPLE];
				render(container, lines);
				effect.animate(draw);
			};
			effect.animate(draw);
		});
	}
}

function render(container: HTMLElement, lines: readonly string[]): void {
	if (container.childElementCount === lines.length && lines.every((line, i) => container.children[i]?.textContent === line)) {
		return;
	}
	container.replaceChildren(
		...lines.map((line) => {
			const element = document.createElement("p");
			element.textContent = line;
			return element;
		}),
	);
}
