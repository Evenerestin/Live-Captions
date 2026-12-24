import * as Watch from "@moq/watch";
import { CaptionOverlay } from "./captions/overlay";
import { broadcastName, RELAY_URL } from "./config";
import { byId } from "./dom";

const { Duration } = Watch.Clock;
const { Effect, Signal } = Watch.Signals;

const ui = {
	canvas: byId("video", HTMLCanvasElement),
	captions: byId("captions", HTMLElement),
	status: byId("status", HTMLElement),
	cc: byId("cc", HTMLButtonElement),
	sound: byId("sound", HTMLButtonElement),
	delay: byId("delay", HTMLInputElement),
	delayValue: byId("delay-value", HTMLOutputElement),
};

const STATUS: Record<Watch.Status, string> = {
	connecting: "Connecting",
	offline: "Waiting for the stream to start",
	loading: "Loading",
	live: "Live",
	error: "The stream cannot be played",
	unsupported: "This browser cannot play the stream",
};

const captionsEnabled = new Signal(true);
// Browsers block sound until the viewer interacts with the page.
const muted = new Signal(true);
const delay = new Signal<Watch.Delay>(Duration.secs(ui.delay.valueAsNumber));

const connection = new Watch.Net.Connection({ url: RELAY_URL, enabled: true });
const player = new Watch.Player({
	origin: connection.origin,
	viewer: { viewers: connection.viewers },
	name: Watch.Net.Path.from(broadcastName()),
	delay,
	video: { canvas: ui.canvas },
	audio: { muted },
});
new CaptionOverlay(player, captionsEnabled, ui.captions);

new Effect((effect) => {
	const status = effect.get(player.broadcast.out.status);
	ui.status.textContent = STATUS[status];
	ui.status.dataset.state = status === "live" ? "live" : "idle";
});

ui.cc.addEventListener("click", () => {
	captionsEnabled.set(!captionsEnabled.peek());
	ui.cc.setAttribute("aria-pressed", String(captionsEnabled.peek()));
});

ui.sound.addEventListener("click", () => {
	muted.set(!muted.peek());
	ui.sound.textContent = muted.peek() ? "Unmute" : "Mute";
});

ui.delay.addEventListener("input", () => {
	ui.delayValue.textContent = `${ui.delay.valueAsNumber.toFixed(1)} s`;
});
// Applying every step of a drag would restart buffering over and over.
ui.delay.addEventListener("change", () => delay.set(Duration.secs(ui.delay.valueAsNumber)));
