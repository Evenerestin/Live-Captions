/**
 * Addresses of the local services. Never put secrets here: this ends up in the browser.
 *
 * The relay is addressed by IP because browsers resolve `localhost` to IPv6 first, and a failed QUIC
 * dial there silently downgrades MoQ to WebSocket.
 */
export const RELAY_URL = new URL(import.meta.env.VITE_RELAY_URL ?? "http://127.0.0.1:4443");
export const BACKEND_WS_URL: string = import.meta.env.VITE_BACKEND_WS_URL ?? "ws://localhost:8080/ws/audio";

export const CAPTION_TRACK = "captions/en";
/** Kept apart from speech, so a sound never waits for a translation or pushes one out. */
export const SOUND_TRACK = "sounds/en";

/** Broadcast name from `?name=`, so several streams can share one relay. */
export function broadcastName(): string {
	const name = new URLSearchParams(location.search).get("name") ?? "demo";
	return `${name.replace(/[^\w-]/g, "") || "demo"}.hang`;
}
