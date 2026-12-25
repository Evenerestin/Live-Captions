// Measures the running backend with WAV files (16 kHz mono) and optional .txt references next to them.
//   node scripts/measure.mjs latency a.wav b.wav ...   streams in real time, reports caption latency;
//     NOTES_FILE=notes.txt sends the speaker's notes along
//   node scripts/measure.mjs wer a.wav b.wav ...       one session per file, reports word error rate
//   node scripts/measure.mjs quality pl_0.wav de_0.wav ...   translation quality per language (the part of the name
//     before "_"); needs the spoken text in pl_0.txt and its English translation in pl_0.en.txt
//   node scripts/measure.mjs notes notes.txt a.wav b.wav ...   every file with and without the speaker's notes; a.names.txt
//     lists the names a caption must contain, and an empty one marks a sentence that has nothing to do with the notes
//   node scripts/measure.mjs sounds applause__1.wav none__2.wav ...   the expected sound is in the file name
import { existsSync, readFileSync } from "node:fs";
import { basename } from "node:path";

const RATE = 16_000;
const FRAME = RATE / 10;
/** The backend queues 30 s of audio and drops the rest, so a fast run may only get this far ahead. */
const HEAD_START_MS = 20_000;
const [mode, ...files] = process.argv.slice(2);
const url = process.env.BACKEND_WS_URL ?? "ws://localhost:8080/ws/audio";
const language = process.env.SPEECH_LANGUAGE ?? "auto";

function readWav(path) {
  const bytes = readFileSync(path);
  let format;
  for (let at = 12; at + 8 <= bytes.length; ) {
    const id = bytes.toString("latin1", at, at + 4);
    const size = bytes.readUInt32LE(at + 4);
    const body = at + 8;
    if (id === "fmt ") {
      format = { tag: bytes.readUInt16LE(body), channels: bytes.readUInt16LE(body + 2), rate: bytes.readUInt32LE(body + 4), bits: bytes.readUInt16LE(body + 14) };
      if (format.channels !== 1 || format.rate !== RATE) throw new Error(`${path}: expected 16 kHz mono`);
    } else if (id === "data") {
      const float = format.tag === 3 && format.bits === 32;
      if (!float && format.bits !== 16) throw new Error(`${path}: unsupported sample format`);
      const width = format.bits / 8;
      const pcm = new Float32Array(Math.floor(Math.min(size, bytes.length - body) / width));
      for (let i = 0; i < pcm.length; i++) {
        pcm[i] = float ? Math.max(-1, Math.min(1, bytes.readFloatLE(body + i * 4))) * 32767 : bytes.readInt16LE(body + i * 2);
      }
      return normalize(pcm);
    }
    at = body + size + (size % 2);
  }
  throw new Error(`${path}: no audio data`);
}

/**
 * Brings a recording to a constant loudness, as a browser's automatic gain control would. Public
 * test sets mix clips more than 40 dB apart, which no single microphone produces.
 */
function normalize(pcm) {
  const rms = Math.sqrt(pcm.reduce((sum, x) => sum + x * x, 0) / pcm.length);
  const gain = (32767 * 10 ** (-23 / 20)) / Math.max(rms, 1);
  return Int16Array.from(pcm, (x) => Math.max(-32767, Math.min(32767, x * gain)));
}

function concat(parts) {
  const out = new Int16Array(parts.reduce((n, p) => n + p.length, 0));
  let at = 0;
  for (const part of parts) {
    out.set(part, at);
    at += part.length;
  }
  return out;
}

/** Streams one recording, in real time or with a head start, and resolves with every caption and the time it arrived. */
function stream(pcm, realtime, notes = "") {
  return new Promise((resolve, reject) => {
    const socket = new WebSocket(url, { headers: { Origin: "http://localhost:5173" } });
    socket.binaryType = "arraybuffer";
    const captions = [];
    let started;
    socket.onerror = () => reject(new Error(`Cannot reach ${url}`));
    socket.onclose = () => resolve(captions);
    socket.onmessage = ({ data }) => {
      const message = JSON.parse(data);
      if (message.type === "error") return reject(new Error(message.message));
      captions.push({ ...message, lag: performance.now() - started - message.end });
    };
    socket.onopen = async () => {
      socket.send(JSON.stringify({ type: "start", sampleRate: RATE, channels: 1, language, notes }));
      started = performance.now();
      for (let at = 0; at < pcm.length; at += FRAME) {
        const chunk = pcm.subarray(at, at + FRAME);
        // A frame can only be sent once its last sample has been spoken.
        const due = started + ((at + chunk.length) / RATE) * 1000 - (realtime ? 0 : HEAD_START_MS);
        if (realtime || due > performance.now()) await new Promise((r) => setTimeout(r, Math.max(0, due - performance.now())));
        const message = new ArrayBuffer(8 + chunk.length * 2);
        new DataView(message).setBigInt64(0, BigInt(at), true);
        new Int16Array(message, 8).set(chunk);
        socket.send(message);
      }
      socket.send(JSON.stringify({ type: "stop" }));
    };
  });
}

const percentile = (values, p) => {
  const sorted = [...values].sort((a, b) => a - b);
  return sorted.length ? Math.round(sorted[Math.min(sorted.length - 1, Math.ceil((p / 100) * sorted.length) - 1)]) : null;
};

const words = (text) => text.toLowerCase().normalize("NFC").replace(/[^\p{L}\p{N}\s]/gu, " ").split(/\s+/).filter(Boolean);

function editDistance(a, b) {
  let row = b.map((_, i) => i + 1);
  row.unshift(0);
  for (let i = 1; i <= a.length; i++) {
    const next = [i];
    for (let j = 1; j <= b.length; j++) {
      next[j] = Math.min(next[j - 1] + 1, row[j] + 1, row[j - 1] + (a[i - 1] === b[j - 1] ? 0 : 1));
    }
    row = next;
  }
  return row[b.length];
}

/**
 * chrF, the usual character n-gram score for translations: 0 to 100, higher is closer to the reference.
 * Orders 1 to 6, spaces ignored, recall weighted twice as much as precision, counts summed over all texts.
 */
function chrf(pairs) {
  let precision = 0;
  let recall = 0;
  let orders = 0;
  for (let n = 1; n <= 6; n++) {
    let matched = 0;
    let produced = 0;
    let wanted = 0;
    for (const { hypothesis, reference } of pairs) {
      const [mine, theirs] = [ngrams(hypothesis, n), ngrams(reference, n)];
      for (const [gram, count] of mine) matched += Math.min(count, theirs.get(gram) ?? 0);
      for (const count of mine.values()) produced += count;
      for (const count of theirs.values()) wanted += count;
    }
    if (!produced || !wanted) continue;
    precision += matched / produced;
    recall += matched / wanted;
    orders++;
  }
  if (!precision || !recall) return 0;
  return (100 * 5 * (precision / orders) * (recall / orders)) / (4 * (precision / orders) + recall / orders);
}

function ngrams(text, n) {
  const characters = [...text.replace(/\s+/g, "")];
  const counts = new Map();
  for (let i = 0; i + n <= characters.length; i++) {
    const gram = characters.slice(i, i + n).join("");
    counts.set(gram, (counts.get(gram) ?? 0) + 1);
  }
  return counts;
}

/** Asks the model exactly what the backend asks, but with a text that has no recognition errors. */
async function translate(text) {
  const java = readFileSync(new URL("../backend/src/main/java/dev/livecaptions/translate/OllamaTranslator.java", import.meta.url), "utf8");
  const prompt = java.match(/PROMPT = """\r?\n([\s\S]*?)"""/)[1].replace(/^ {12}/gm, "").replace(/\\\r?\n/g, "");
  const response = await fetch(`${process.env.OLLAMA_BASE_URL ?? "http://127.0.0.1:11434"}/api/chat`, {
    method: "POST",
    body: JSON.stringify({
      model: process.env.LLM_MODEL ?? "translategemma:4b",
      messages: [{ role: "user", content: prompt.replace("%s", () => text) }],
      options: { temperature: 0, num_ctx: 2048, num_predict: 256 },
      stream: false,
    }),
  });
  if (!response.ok) throw new Error(`Ollama answered ${response.status}`);
  return (await response.json()).message.content.trim();
}

if (mode === "latency") {
  const silence = new Int16Array(RATE * 1.5);
  const notes = process.env.NOTES_FILE ? readFileSync(process.env.NOTES_FILE, "utf8") : "";
  const captions = await stream(concat(files.flatMap((f) => [readWav(f), silence])), true, notes);
  const finals = (kind) => captions.filter((c) => c.kind === kind && c.final);
  const source = new Map(finals("source").map((c) => [c.id, c]));
  for (const c of captions.filter((c) => c.final)) console.log(`${c.kind.padEnd(7)} #${c.id} +${Math.round(c.lag)} ms  ${c.text}`);
  // Speech that is already English passes straight through and would hide the cost of translating.
  for (const c of captions.filter((c) => c.kind === "sound")) console.log(`${c.text} starts at ${c.start} ms`);
  const translated = finals("english").filter((c) => source.get(c.id)?.text !== c.text);
  const report = (name, values) => console.log(`${name}: n=${values.length} p50=${percentile(values, 50)} ms p95=${percentile(values, 95)} ms`);
  report("end of speech -> transcript", [...source.values()].map((c) => c.lag));
  report("transcript -> translation", translated.map((c) => c.lag - source.get(c.id).lag));
  report("end of speech -> translation", translated.map((c) => c.lag));
} else if (mode === "wer") {
  let errors = 0;
  let total = 0;
  let audio = 0;
  const started = performance.now();
  for (const file of files) {
    const reference = file.replace(/\.wav$/i, ".txt");
    if (!existsSync(reference)) throw new Error(`${reference} is missing`);
    const pcm = readWav(file);
    audio += pcm.length / RATE;
    const captions = await stream(pcm, false);
    const hypothesis = captions.filter((c) => c.kind === "source" && c.final).map((c) => c.text).join(" ");
    const expected = words(readFileSync(reference, "utf8"));
    const distance = editDistance(expected, words(hypothesis));
    errors += distance;
    total += expected.length;
    console.log(`${file}: ${distance}/${expected.length}  ${hypothesis}`);
  }
  console.log(`WER: ${((errors / total) * 100).toFixed(1)}% over ${total} words, ${files.length} files, ${audio.toFixed(0)} s of audio`);
  console.log(`Wall time including translation: ${((performance.now() - started) / 1000).toFixed(0)} s`);
} else if (mode === "quality") {
  const byLanguage = Map.groupBy(files, (file) => basename(file).split("_")[0]);
  for (const [name, group] of byLanguage) {
    const spoken = [];
    const written = [];
    let errors = 0;
    let total = 0;
    let lost = 0;
    let sentences = 0;
    for (const file of group) {
      const text = readFileSync(file.replace(/\.wav$/i, ".txt"), "utf8").trim();
      const reference = readFileSync(file.replace(/\.wav$/i, ".en.txt"), "utf8").trim();
      const finals = (await stream(readWav(file), false)).filter((c) => c.final);
      const join = (kind) => finals.filter((c) => c.kind === kind).map((c) => c.text).join(" ");
      const source = finals.filter((c) => c.kind === "source").length;
      sentences += source;
      lost += source - finals.filter((c) => c.kind === "english").length;
      // Japanese is written without spaces, so its error rate counts characters.
      const units = (value) => (name === "ja" ? [...words(value).join("")] : words(value));
      const expected = units(text);
      errors += editDistance(expected, units(join("source")));
      total += expected.length;
      spoken.push({ hypothesis: join("english"), reference });
      written.push({ hypothesis: await translate(text), reference });
      console.log(`${basename(file)} chrF ${chrf(spoken.slice(-1)).toFixed(0)} / ${chrf(written.slice(-1)).toFixed(0)}\n  heard      ${join("source")}\n  caption    ${join("english")}\n  from text  ${written.at(-1).hypothesis}\n  reference  ${reference}`);
    }
    console.log(`RESULT ${name}: ${group.length} files, chrF from speech ${chrf(spoken).toFixed(1)}, from exact text ${chrf(written).toFixed(1)}, recognition errors ${((errors / total) * 100).toFixed(1)}% of ${total}, ${lost} of ${sentences} captions without a translation`);
  }
} else if (mode === "notes") {
  const [notesFile, ...recordings] = files;
  const notes = readFileSync(notesFile, "utf8");
  const terms = notes.split(/\r?\n/).map((line) => line.split(":")[0].trim()).filter(Boolean);
  const plain = (text) => text.toLowerCase();
  const tally = { without: { found: 0, wrong: 0 }, with: { found: 0, wrong: 0 } };
  let wanted = 0;
  for (const file of recordings) {
    const names = readFileSync(file.replace(/\.wav$/i, ".names.txt"), "utf8").split(/\r?\n/).filter(Boolean);
    wanted += names.length;
    const pcm = readWav(file);
    console.log(`${basename(file)}  ${names.join(", ") || "(nothing from the notes)"}`);
    // Two sessions at once: this mode compares texts, not times.
    const [without, using] = await Promise.all([stream(pcm, false), stream(pcm, false, notes)]);
    const text = (captions, kind) => captions.filter((c) => c.kind === kind && c.final).map((c) => c.text).join(" ");
    console.log(`  heard    ${text(using, "source")}`);
    for (const [run, captions] of [["without", without], ["with", using]]) {
      const caption = text(captions, "english");
      const found = names.filter((name) => plain(caption).includes(plain(name)));
      const wrong = terms.filter((term) => plain(caption).includes(plain(term)) && !names.some((name) => plain(name).includes(plain(term)) || plain(term).includes(plain(name))));
      tally[run].found += found.length;
      tally[run].wrong += wrong.length;
      console.log(`  ${run.padEnd(8)} ${caption}${wrong.length ? `   WRONG: ${wrong.join(", ")}` : ""}`);
    }
  }
  for (const [run, { found, wrong }] of Object.entries(tally)) {
    console.log(`${run} notes: ${found} of ${wanted} names right, ${wrong} names that were not said`);
  }
} else if (mode === "sounds") {
  const tally = new Map();
  for (const file of files) {
    const expected = basename(file).split("__")[0];
    const captions = await stream(readWav(file), false);
    const heard = [...new Set(captions.filter((c) => c.kind === "sound").map((c) => c.text.slice(1, -1)))];
    const row = tally.get(expected) ?? { files: 0, found: 0, wrong: 0 };
    tally.set(expected, row);
    row.files++;
    if (heard.includes(expected)) row.found++;
    if (heard.some((sound) => sound !== expected)) row.wrong++;
    console.log(`${basename(file)}: ${heard.join(", ") || "-"}`);
  }
  for (const [name, { files: n, found, wrong }] of tally) {
    console.log(`${name}: ${name === "none" ? "" : `found in ${found} of ${n}, `}a wrong sound in ${wrong} of ${n}`);
  }
} else {
  console.error("Usage: node scripts/measure.mjs latency|wer|quality|notes|sounds file.wav ...");
  process.exit(2);
}
