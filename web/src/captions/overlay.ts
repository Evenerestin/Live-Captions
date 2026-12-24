import * as Watch from "@moq/watch";
import { CAPTION_TRACK } from "../config";
import { CaptionScheduler } from "./scheduler";
import type { TranscriptCue } from "./timeline";

const { Catalog, Container } = Watch.Hang;
const { Duration } = Watch.Clock;

/** A superseded sentence is still worth delivering this long, e.g. while its translation is late. */
const MAX_AGE = Duration.secs(15);

/**
 * Subscribes to the caption track and draws it over the video, on the player's clock.
 *
 * The library's own renderer hides a caption the moment its speech ends, which makes a translation
 * that arrives around that time flash by. See docs/DECISIONS.md.
 */
export class CaptionOverlay {
	readonly #scope = new Watch.Signals.Effect();
	readonly #scheduler = new CaptionScheduler();

	constructor(player: Watch.Player, enabled: Watch.Signals.Getter<boolean>, container: HTMLElement) {
		this.#scope.run((effect) => {
			if (!effect.get(enabled)) return;
			const config = effect.get(player.broadcast.out.catalog)?.text?.renditions[CAPTION_TRACK];
			const broadcast = effect.get(player.broadcast.out.active);
			if (config?.format !== "transcript" || !broadcast) return;

			const subscriber = broadcast.track(Catalog.track(config, CAPTION_TRACK)).subscribe({
				ranges: [
					{ start: { live: { min: Duration.ZERO, max: MAX_AGE } }, priority: Catalog.PRIORITY.text, order: "ascending" },
				],
			});
			effect.cleanup(() => subscriber.close());
			effect.cleanup(() => this.#scheduler.clear());
			effect.spawn(() => this.#receive(effect, subscriber, player.sync));

			const draw = () => {
				const now = player.sync.now()?.asSecs();
				render(container, now === undefined ? [] : this.#scheduler.visible(now));
				effect.animate(draw);
			};
			effect.animate(draw);
			effect.cleanup(() => render(container, []));
		});
	}

	close(): void {
		this.#scope.close();
	}

	async #receive(effect: Watch.Signals.Effect, subscriber: Watch.Net.Track.Subscriber, sync: Watch.Sync) {
		const format = new Container.Legacy.Format("data");
		try {
			for (;;) {
				const group = await subscriber.recvGroup();
				if (!group) return;
				// Each group is one sentence and stays open for revisions, so read them side by side.
				effect.spawn(async () => {
					try {
						for (let frame = await group.readFrame(); frame; frame = await group.readFrame()) {
							for (const { payload } of format.decode(frame.payload)) {
								const cue = parseCue(payload);
								if (cue) this.#scheduler.add(cue, sync.now()?.asSecs() ?? cue.start);
							}
						}
					} catch (error) {
						console.debug("Caption group ended early", error);
					} finally {
						group.close();
					}
				});
			}
		} catch (error) {
			console.debug("Caption subscription ended", error);
		}
	}
}

/** Anyone may publish to a relay, so the payload is untrusted. */
function parseCue(payload: Uint8Array): TranscriptCue | undefined {
	try {
		return Catalog.TranscriptSchema.parse(JSON.parse(new TextDecoder().decode(payload))) as TranscriptCue;
	} catch {
		console.warn("Ignoring an invalid caption");
		return undefined;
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
