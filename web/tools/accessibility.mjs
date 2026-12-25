// Checks every page against WCAG 2.2 A and AA rules with axe, plus what axe cannot see: reflow on a
// narrow screen and reaching every control with the keyboard. Needs Edge or Chrome, no backend.
//   npm run a11y              (set A11Y_BROWSER=chrome to use Chrome)
import { AxeBuilder } from "@axe-core/playwright";
import { chromium } from "playwright-core";
import { createServer } from "vite";

const TAGS = ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa", "wcag22aa"];
const COLORS = ["white-on-black", "yellow-on-black", "black-on-white"];
const FOCUSABLE = "a[href], button, select, textarea, input, summary, [tabindex='0']";
const problems = [];

const server = await createServer({ server: { port: 0, strictPort: false }, logLevel: "error" });
await server.listen();
const origin = server.resolvedUrls.local[0];
const browser = await chromium.launch({ channel: process.env.A11Y_BROWSER ?? (process.platform === "win32" ? "msedge" : "chrome") });
const context = await browser.newContext({ viewport: { width: 1280, height: 900 } });
const page = await context.newPage();

async function audit(name) {
	const { violations, passes, incomplete } = await new AxeBuilder({ page }).withTags(TAGS).analyze();
	for (const { id, help, nodes } of violations) {
		problems.push(`${name}: ${id}, ${help}: ${nodes.map((node) => node.target.join(" ")).join("; ")}`);
	}
	console.log(`${name}: ${passes.length} rules passed, ${violations.length} failed, ${incomplete.length} need a person`);
	for (const { id, nodes } of incomplete) console.log(`  check by hand: ${id} on ${nodes.length} element(s)`);
}

async function checkKeyboard(name) {
	const expected = await page.locator(FOCUSABLE).evaluateAll((all) => all.filter((e) => !e.disabled && e.checkVisibility()).length);
	await page.evaluate(() => document.activeElement?.blur());
	const reached = new Set();
	// Between the last control and the first, focus passes through the browser itself.
	for (let i = 0; i < expected + 2; i++) {
		await page.keyboard.press("Tab");
		const focus = await page.evaluate(() => {
			const element = document.activeElement;
			if (element === document.body) return undefined;
			const label = element.id || element.getAttribute("name") || element.textContent.trim();
			return { label, outlined: getComputedStyle(element).outlineStyle !== "none" };
		});
		if (!focus) continue;
		reached.add(focus.label);
		if (!focus.outlined) problems.push(`${name}: focus is not visible on ${focus.label}`);
	}
	if (reached.size !== expected) problems.push(`${name}: keyboard reached ${reached.size} of ${expected} controls`);
	console.log(`${name}: keyboard reached ${reached.size} of ${expected} controls`);
}

async function checkReflow(name) {
	// 320 px is what WCAG 1.4.10 asks for, the same as 400% zoom on a 1280 px screen.
	await page.setViewportSize({ width: 320, height: 640 });
	const overflow = await page.evaluate(() => document.documentElement.scrollWidth - document.documentElement.clientWidth);
	if (overflow > 0) problems.push(`${name}: scrolls sideways by ${overflow} px at 320 px`);
	await audit(`${name} at 320 px`);
	await page.setViewportSize({ width: 1280, height: 900 });
}

try {
	for (const path of ["", "publish.html", "watch.html"]) {
		const name = path || "index.html";
		await page.goto(origin + path);
		await audit(name);
		if (path === "publish.html") {
			await page.locator("summary").click();
			await audit(`${name}, notes open`);
		}
		if (path === "watch.html") {
			await page.locator("summary").click();
			await page.locator(".captions p").waitFor();
			for (const colors of COLORS) {
				await page.selectOption("[name=colors]", colors);
				await audit(`${name}, settings open, ${colors}`);
			}
		}
		await checkKeyboard(name);
		await checkReflow(name);
	}
} finally {
	await browser.close();
	await server.close();
}

if (problems.length > 0) {
	console.error(`\n${problems.length} problem(s):\n${problems.join("\n")}`);
	// Shown on the run page, where the full log is only for people who are signed in.
	if (process.env.GITHUB_ACTIONS) for (const problem of problems) console.log(`::error::${problem}`);
	process.exit(1);
}
console.log("\nNo problems found");
