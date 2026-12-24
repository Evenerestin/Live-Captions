import * as Watch from "@moq/watch";
import type { TranscriptCue } from "./timeline";

const { Catalog, Container } = Watch.Hang;
const { Duration } = Watch.Clock;

/** A superseded sentence is still worth delivering this long, e.g. while its translation is late. */
const MAX_AGE = Duration.secs(15);

/** Subscribes to one caption track for as long as the broadcast offers it. */
export function subscribeToCaptions(
	scope: Watch.Signals.Effect,
	player: Watch.Player,
	name: string,
	onCue: (cue: TranscriptCue) => void,
	onEnd: () => void,
): void {
	scope.run((effect) => {
		const config = effect.get(player.broadcast.out.catalog)?.text?.renditions[name];
		const broadcast = effect.get(player.broadcast.out.active);
		if (config?.format !== "transcript" || !broadcast) return;

		const subscriber = broadcast.track(Catalog.track(config, name)).subscribe({
			ranges: [
				{ start: { live: { min: Duration.ZERO, max: MAX_AGE } }, priority: Catalog.PRIORITY.text, order: "ascending" },
			],
		});
		effect.cleanup(() => subscriber.close());
		effect.cleanup(onEnd);
		effect.spawn(() => receive(effect, subscriber, onCue));
	});
}

async function receive(
	effect: Watch.Signals.Effect,
	subscriber: Watch.Net.Track.Subscriber,
	onCue: (cue: TranscriptCue) => void,
) {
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
							if (cue) onCue(cue);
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

/** Anyone may publish to a relay, so the payload is untrusted. */
function parseCue(payload: Uint8Array): TranscriptCue | undefined {
	try {
		return Catalog.TranscriptSchema.parse(JSON.parse(new TextDecoder().decode(payload))) as TranscriptCue;
	} catch {
		console.warn("Ignoring an invalid caption");
		return undefined;
	}
}
