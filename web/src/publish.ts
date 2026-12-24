import * as Publish from "@moq/publish";
import { CaptionPublisher } from "./captions/publisher";
import type { Caption } from "./captions/protocol";
import { SpeechClient } from "./captions/speech-client";
import { BACKEND_WS_URL, broadcastName, RELAY_URL } from "./config";
import { byId } from "./dom";
import { summary } from "./stats";

const RECONNECT_MS = 2000;
const VISIBLE_CAPTIONS = 4;
/** A few seconds of capture callbacks, so a busy tab does not lose audio. */
const AUDIO_QUEUE = 256;

const LANGUAGES: Record<string, string> = {
	en: "English",
	pl: "Polish",
	ar: "Arabic",
	cs: "Czech",
	nl: "Dutch",
	fr: "French",
	de: "German",
	hi: "Hindi",
	it: "Italian",
	ja: "Japanese",
	ko: "Korean",
	pt: "Portuguese",
	ru: "Russian",
	es: "Spanish",
	sv: "Swedish",
	tr: "Turkish",
	uk: "Ukrainian",
	vi: "Vietnamese",
};

const ui = {
	preview: byId("preview", HTMLVideoElement),
	toggle: byId("toggle", HTMLButtonElement),
	language: byId("language", HTMLSelectElement),
	status: byId("status", HTMLElement),
	error: byId("error", HTMLElement),
	source: byId("source", HTMLElement),
	english: byId("english", HTMLElement),
	sourceLag: byId("source-lag", HTMLOutputElement),
	englishLag: byId("english-lag", HTMLOutputElement),
	viewer: byId("viewer", HTMLAnchorElement),
};

for (const [tag, name] of Object.entries(LANGUAGES)) ui.language.add(new Option(name, tag));
ui.viewer.search = location.search;

const lags = { source: [] as number[], english: [] as number[] };
let stop: (() => void) | undefined;

ui.toggle.addEventListener("click", () => {
	if (stop) {
		stop();
		stop = undefined;
	} else {
		stop = goLive();
	}
	ui.language.disabled = stop !== undefined;
	ui.toggle.textContent = stop ? "Stop streaming" : "Start streaming";
	ui.toggle.classList.toggle("primary", !stop);
});

function goLive(): () => void {
	const connection = new Publish.Net.Connection({ url: RELAY_URL, enabled: true });
	const camera = new Publish.Source.Camera({ enabled: true });
	const microphone = new Publish.Source.Microphone({
		enabled: true,
		// Speech detection misses very quiet input, so let the browser even out the level.
		constraints: { autoGainControl: true, noiseSuppression: true, echoCancellation: true },
	});
	const scope = new Publish.Signals.Effect();

	const video = new Publish.Video.Capture({
		source: scope.computed((effect) => effect.get(camera.out.source)?.video),
		orientation: camera.out.orientation,
	});
	const audio = new Publish.Audio.Capture({
		source: scope.computed((effect) => effect.get(microphone.out.source)?.audio),
	});
	const broadcast = new Publish.Broadcast({
		origin: connection.origin,
		enabled: true,
		name: Publish.Net.Path.from(broadcastName()),
		display: video.out.display,
		rotation: video.out.rotation,
	});
	const videoEncoder = new Publish.Video.Encoder("video", { broadcast, capture: video, enabled: true });
	const audioEncoder = new Publish.Audio.Encoder("audio", { broadcast, capture: audio, enabled: true });
	const captions = new CaptionPublisher(broadcast);

	showPreview(scope, camera);
	showStatus(scope, connection, [camera, microphone]);
	const stopCaptioning = captionSpeech(scope, audio, captions);

	return () => {
		stopCaptioning();
		captions.close();
		scope.close();
		for (const part of [videoEncoder, audioEncoder, broadcast, video, audio, camera, microphone, connection]) {
			part.close();
		}
		setStatus("Offline");
	};
}

/** Sends microphone audio to the backend and publishes what comes back. Reconnects on its own. */
function captionSpeech(scope: Publish.Signals.Effect, audio: Publish.Audio.Capture, captions: CaptionPublisher) {
	let client: SpeechClient | undefined;
	let retry: ReturnType<typeof setTimeout> | undefined;
	let stopped = false;

	const connect = () => {
		let sampleZero = 0;
		let refused = false;
		client = new SpeechClient(BACKEND_WS_URL, ui.language.value, {
			open(mediaMs) {
				sampleZero = mediaMs;
				captions.startSession(mediaMs);
				ui.error.textContent = "";
			},
			caption(caption) {
				if (stopped) return;
				if (caption.kind === "english") captions.publish(caption);
				showCaption(caption, sampleZero);
			},
			error(message) {
				refused = true;
				ui.error.textContent = `Captions stopped: ${message}`;
			},
			close() {
				if (stopped) return;
				if (!refused) ui.error.textContent = "Captions are unavailable. The video keeps streaming while we reconnect.";
				retry = setTimeout(connect, RECONNECT_MS);
			},
		});
	};
	connect();

	scope.run((effect) => {
		const frames = effect.get(audio.out.frames);
		const format = effect.get(audio.out.format);
		if (!frames || !format) return;
		const reader = frames.subscribe(effect, AUDIO_QUEUE).getReader();
		effect.spawn(async () => {
			for (;;) {
				const { done, value } = await reader.read();
				if (done) return;
				client?.push(value.channels, format.sampleRate, value.timestamp.asMillis());
			}
		});
	});

	return () => {
		stopped = true;
		clearTimeout(retry);
		client?.stop();
	};
}

function showCaption(caption: Caption, sampleZero: number): void {
	const list = ui[caption.kind];
	let line = list.lastElementChild as HTMLElement | null;
	if (!line || line.dataset.final === "true") {
		line = document.createElement("p");
		list.append(line);
		while (list.childElementCount > VISIBLE_CAPTIONS) list.firstElementChild?.remove();
	}
	line.dataset.final = String(caption.final);
	line.textContent = caption.text;

	if (caption.final) {
		lags[caption.kind].push(Publish.MediaClock.now().asMillis() - sampleZero - caption.end);
		ui.sourceLag.textContent = summary(lags.source);
		ui.englishLag.textContent = summary(lags.english);
	}
}

function showPreview(scope: Publish.Signals.Effect, camera: Publish.Source.Camera): void {
	scope.run((effect) => {
		const source = effect.get(camera.out.source)?.video;
		const track = source instanceof MediaStreamTrack ? source : source && "track" in source ? source.track : undefined;
		ui.preview.srcObject = track instanceof MediaStreamTrack ? new MediaStream([track]) : null;
		effect.cleanup(() => {
			ui.preview.srcObject = null;
		});
	});
}

type Device = Publish.Source.Camera | Publish.Source.Microphone;

function showStatus(scope: Publish.Signals.Effect, connection: Publish.Net.Connection, devices: Device[]): void {
	scope.run((effect) => {
		const connected = effect.get(connection.status) === "connected";
		const states = devices.map((device) => effect.get(device.out.state).kind);
		if (states.includes("ended")) setStatus("No access to the camera or microphone");
		else if (states.includes("prompting")) setStatus("Waiting for the camera and microphone");
		else if (!connected) setStatus("Connecting to the relay");
		else setStatus("Live", true);
	});
}

function setStatus(text: string, live = false): void {
	ui.status.textContent = text;
	ui.status.dataset.state = live ? "live" : "idle";
}
