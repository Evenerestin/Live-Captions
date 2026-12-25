// Runs in the browser for viewers.mjs: viewers that download everything a real one does, but neither
// decode nor draw it, so that many fit on one computer.
import * as Watch from "@moq/watch";
import { broadcastName, CAPTION_TRACK, RELAY_URL } from "../src/config";

const { Catalog, Container } = Watch.Hang;
const { Duration } = Watch.Clock;

const viewers = [];
window.addViewers = (count) => {
	while (viewers.length < count) viewers.push(join());
};
window.readViewers = () =>
	viewers.map(({ connection, bytes, frames, captions }) => ({
		connected: connection.status.peek() === "connected",
		bytes,
		frames,
		captions,
	}));

function join() {
	// Connections to one address are shared by default, which would make all viewers a single client.
	const connection = new Watch.Net.Connection({ url: RELAY_URL, enabled: true, share: false });
	const broadcast = new Watch.Broadcast({
		origin: connection.origin,
		name: Watch.Net.Path.from(broadcastName()),
		enabled: true,
	});
	const viewer = { connection, bytes: 0, frames: 0, captions: [] };
	const format = new Container.Legacy.Format("data");
	const catalog = new Watch.Signals.Effect();
	const names = (kind) => Object.entries(broadcast.out.catalog.peek()?.[kind]?.renditions ?? {});
	let started = false;

	catalog.run((effect) => {
		const active = effect.get(broadcast.out.active);
		const ready = effect.get(broadcast.out.catalog);
		// Later catalogs only refine the renditions, and subscribing again would count media twice.
		if (started || !active || !ready?.video || !ready.audio || !ready.text) return;
		started = true;
		const [video] = names("video");
		const [audio] = names("audio");
		const text = names("text").find(([name]) => name === CAPTION_TRACK);
		receive(active, video, Catalog.PRIORITY.video, () => viewer.frames++);
		receive(active, audio, Catalog.PRIORITY.audio, () => {});
		receive(active, text, Catalog.PRIORITY.text, (payload) => {
			const at = Date.now();
			for (const frame of format.decode(payload)) {
				viewer.captions.push({ at, text: JSON.parse(new TextDecoder().decode(frame.payload)).text });
			}
		});
	});

	async function receive(active, [name, config], priority, onFrame) {
		const subscriber = active.track(Catalog.track(config, name)).subscribe({
			ranges: [{ start: { live: { min: Duration.ZERO, max: Duration.secs(15) } }, priority, order: "ascending" }],
		});
		for (let group = await subscriber.recvGroup(); group; group = await subscriber.recvGroup()) read(group, onFrame);
	}

	async function read(group, onFrame) {
		for (let frame = await group.readFrame(); frame; frame = await group.readFrame()) {
			viewer.bytes += frame.payload.byteLength;
			onFrame(frame.payload);
		}
		group.close();
	}
	return viewer;
}
