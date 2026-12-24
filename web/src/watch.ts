import * as Watch from "@moq/watch";
import { CaptionOverlay } from "./captions/overlay";
import { type CaptionSettings, parseSettings, SETTING_NAMES } from "./captions/settings";
import { TranscriptPanel } from "./captions/transcript-panel";
import { broadcastName, RELAY_URL } from "./config";
import { byId } from "./dom";

const { Duration } = Watch.Clock;
const { Effect, Signal } = Watch.Signals;

const SETTINGS_KEY = "caption-settings";

const ui = {
	stage: byId("stage", HTMLElement),
	canvas: byId("video", HTMLCanvasElement),
	captions: byId("captions", HTMLElement),
	status: byId("status", HTMLElement),
	cc: byId("cc", HTMLButtonElement),
	sound: byId("sound", HTMLButtonElement),
	fullscreen: byId("fullscreen", HTMLButtonElement),
	delay: byId("delay", HTMLInputElement),
	delayValue: byId("delay-value", HTMLElement),
	settings: byId("settings", HTMLDetailsElement),
	settingsForm: byId("settings-form", HTMLFormElement),
	settingsReset: byId("settings-reset", HTMLButtonElement),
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
const soundsEnabled = new Signal(true);
const adjusting = new Signal(false);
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
const transcript = new TranscriptPanel({
	list: byId("transcript", HTMLElement),
	empty: byId("transcript-empty", HTMLElement),
	announce: byId("announce", HTMLInputElement),
	download: byId("download", HTMLButtonElement),
});
new CaptionOverlay(player, ui.captions, {
	captions: captionsEnabled,
	sounds: soundsEnabled,
	sample: adjusting,
	onLine: (line) => transcript.add(line),
});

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

ui.fullscreen.hidden = !document.fullscreenEnabled;
ui.fullscreen.addEventListener("click", () => {
	ui.stage.requestFullscreen().catch((error) => console.warn("Full screen was refused", error));
});

showDelay();
ui.delay.addEventListener("input", showDelay);
// Applying every step of a drag would restart buffering over and over.
ui.delay.addEventListener("change", () => delay.set(Duration.secs(ui.delay.valueAsNumber)));

function showDelay(): void {
	const seconds = ui.delay.valueAsNumber.toFixed(1);
	ui.delayValue.textContent = `${seconds} s`;
	ui.delay.setAttribute("aria-valuetext", `${seconds} seconds`);
}

applySettings(parseSettings(localStorage.getItem(SETTINGS_KEY)));
ui.settings.addEventListener("toggle", () => adjusting.set(ui.settings.open));
ui.settingsForm.addEventListener("change", () => {
	const chosen = Object.fromEntries(new FormData(ui.settingsForm));
	localStorage.setItem(SETTINGS_KEY, JSON.stringify(chosen));
	applySettings(parseSettings(JSON.stringify(chosen)));
});
ui.settingsReset.addEventListener("click", () => {
	localStorage.removeItem(SETTINGS_KEY);
	applySettings(parseSettings(null));
});

function applySettings(settings: CaptionSettings): void {
	for (const name of SETTING_NAMES) {
		const field = ui.settingsForm.elements.namedItem(name);
		if (field instanceof HTMLSelectElement) field.value = settings[name];
		// The stylesheet reads these, see .captions[data-size] and the rest.
		ui.captions.dataset[name] = settings[name];
	}
	soundsEnabled.set(settings.sounds === "on");
}
