import { formatLine, formatTime, type TranscriptLine } from "./transcript";

/** How close to the end still counts as following along. */
const FOLLOW_PX = 40;

type Elements = { list: HTMLElement; empty: HTMLElement; announce: HTMLInputElement; download: HTMLButtonElement };

/** The readable history next to the video. It lives in this page only and is gone when it closes. */
export class TranscriptPanel {
	readonly #ui: Elements;
	readonly #lines: string[] = [];

	constructor(ui: Elements) {
		this.#ui = ui;
		// Off by default: a screen reader talking over the stream must be the viewer's choice.
		ui.announce.addEventListener("change", () => {
			ui.list.setAttribute("aria-live", ui.announce.checked ? "polite" : "off");
		});
		ui.download.addEventListener("click", () => this.#download());
	}

	add({ text, age }: TranscriptLine): void {
		const { list } = this.#ui;
		const shownAt = new Date(Date.now() - age * 1000);
		const time = document.createElement("time");
		time.textContent = formatTime(shownAt);
		const item = document.createElement("li");
		item.append(time, text);

		// Someone reading back must not lose their place.
		const following = list.scrollHeight - list.scrollTop - list.clientHeight < FOLLOW_PX;
		list.append(item);
		if (following) list.scrollTop = list.scrollHeight;

		this.#lines.push(formatLine(shownAt, text));
		this.#ui.empty.hidden = true;
		this.#ui.download.disabled = false;
	}

	#download(): void {
		const url = URL.createObjectURL(new Blob([`${this.#lines.join("\r\n")}\r\n`], { type: "text/plain;charset=utf-8" }));
		const link = document.createElement("a");
		link.href = url;
		link.download = "transcript.txt";
		link.click();
		URL.revokeObjectURL(url);
	}
}
