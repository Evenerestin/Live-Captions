const OPTIONS = {
	size: ["medium", "small", "large", "xlarge"],
	colors: ["white-on-black", "yellow-on-black", "black-on-white"],
	background: ["translucent", "solid"],
	position: ["bottom", "top"],
	sounds: ["on", "off"],
} as const;

type Name = keyof typeof OPTIONS;
/** How this viewer wants captions to look. The first option of each is the default. */
export type CaptionSettings = Record<Name, string>;

export const SETTING_NAMES = Object.keys(OPTIONS) as Name[];

/** Reads saved settings; anything missing or unknown falls back to its default. */
export function parseSettings(json: string | null): CaptionSettings {
	let saved: Partial<Record<string, unknown>> = {};
	try {
		saved = Object(JSON.parse(json ?? "{}"));
	} catch {
		// Damaged storage is the same as none.
	}
	return Object.fromEntries(
		SETTING_NAMES.map((name) => {
			const options: readonly unknown[] = OPTIONS[name];
			return [name, options.includes(saved[name]) ? saved[name] : options[0]];
		}),
	) as CaptionSettings;
}
