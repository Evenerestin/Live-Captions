// Measures how captions and video reach a growing audience. Start the app first (scripts/start.ps1).
//   npm run viewers -- speech.wav [viewers...]      the recording is played in a loop as the microphone
import { resolve } from "node:path";
import { chromium } from "playwright-core";

const APP = "http://localhost:5173";
const STAGE_MS = 35_000;
/** Time for new viewers to connect before counting starts. */
const SETTLE_MS = 4000;
/** Captions sent this close to the end may still be on their way. */
const TAIL_MS = 1000;

const [wav, ...counts] = process.argv.slice(2);
if (!wav) {
	console.error("Usage: npm run viewers -- speech.wav [viewers...]");
	process.exit(2);
}
const stages = counts.length > 0 ? counts.map(Number) : [1, 5, 20];
const sleep = (ms) => new Promise((done) => setTimeout(done, ms));
const percentile = (values, p) => {
	const sorted = [...values].sort((a, b) => a - b);
	return sorted[Math.max(0, Math.ceil((p / 100) * sorted.length) - 1)];
};

const browser = await chromium.launch({
	channel: process.env.A11Y_BROWSER ?? (process.platform === "win32" ? "msedge" : "chrome"),
	args: [
		"--use-fake-ui-for-media-stream",
		"--use-fake-device-for-media-stream",
		`--use-file-for-fake-audio-capture=${resolve(wav).replaceAll("\\", "/")}`,
	],
});
try {
	const context = await browser.newContext({ permissions: ["camera", "microphone"] });
	const query = "?name=viewer-test";
	const sender = await context.newPage();
	await sender.goto(`${APP}/publish.html${query}`);
	// The sender page shows a caption in the same step in which it publishes it.
	await sender.evaluate(() => {
		window.sent = [];
		const list = document.getElementById("english");
		const seen = new Set();
		new MutationObserver(() => {
			for (const line of list.children) {
				if (line.dataset.final !== "true" || line.textContent.startsWith("[") || seen.has(line)) continue;
				seen.add(line);
				window.sent.push({ at: Date.now(), text: line.textContent });
			}
		}).observe(list, { childList: true, subtree: true, attributes: true, characterData: true });
	});
	await sender.click("#toggle");
	await sender.locator("#status[data-state=live]").waitFor();
	const audience = await context.newPage();
	audience.on("pageerror", (error) => console.error("viewer page:", error.message));
	await audience.goto(`${APP}/tools/viewers.html${query}`);

	for (const count of stages) {
		await audience.evaluate((n) => window.addViewers(n), count);
		await sleep(SETTLE_MS);
		const before = await audience.evaluate(() => window.readViewers());
		const from = Date.now();
		await sleep(STAGE_MS);
		const after = await audience.evaluate(() => window.readViewers());
		const to = Date.now();
		const sent = (await sender.evaluate(() => window.sent)).filter(({ at }) => at >= from && at < to - TAIL_MS);

		const delays = [];
		for (const { captions } of after) {
			for (const { at, text } of sent) {
				const arrived = captions.find((caption) => caption.text === text && caption.at >= at - 50);
				if (arrived) delays.push(arrived.at - at);
			}
		}
		const seconds = (to - from) / 1000;
		const rate = (key, scale) => after.map((viewer, i) => ((viewer[key] - before[i][key]) / seconds) * scale);
		const range = (values, digits) => `${Math.min(...values).toFixed(digits)}-${Math.max(...values).toFixed(digits)}`;
		console.log(
			[
				`${count} viewer(s), ${after.filter((viewer) => viewer.connected).length} connected`,
				`captions delivered ${delays.length} of ${sent.length * count}`,
				`delay p50 ${percentile(delays, 50)} ms, p95 ${percentile(delays, 95)} ms, max ${Math.max(...delays)} ms`,
				`video ${range(rate("frames", 1), 1)} frames/s`,
				`${range(rate("bytes", 8e-6), 2)} Mbit/s each`,
			].join("; "),
		);
	}
	console.log(`Sender page, delay after the end of speech: ${await sender.innerText("#english-lag")}`);
} finally {
	await browser.close();
}
