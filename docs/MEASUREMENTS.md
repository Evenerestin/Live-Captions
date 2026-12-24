# Measurements

Taken on 24 December 2026. Reproduce with `scripts/measure.mjs` against the running backend.

## Setup

| | |
|---|---|
| CPU | AMD Ryzen 5 5600H, 6 cores |
| GPU | NVIDIA GeForce RTX 3050 Laptop, 4 GB (translation only, about half of the model fits) |
| Memory | 16 GB |
| OS | Windows 11 |
| Speech model | Nemotron 3.5 ASR streaming 0.6B, int8, 560 ms chunks, 4 CPU threads |
| Translation model | `translategemma:4b` in Ollama 0.40.25 |
| Sound model | CED-mini, int8, 1 CPU thread |
| Audio | [FLEURS](https://huggingface.co/datasets/google/fleurs) test set, 12 Polish and 12 English recordings, leveled to the same loudness |

## Delay

Polish speech streamed in real time, 13 sentences. The delay counts from the end of the last spoken word, so it includes the 700 ms of silence that marks the end of a sentence.

| Step | p50 | p95 |
|---|---|---|
| End of speech to transcript | 0.95 s | 1.05 s |
| Transcript to translation | 1.64 s | 2.07 s |
| End of speech to English caption | 2.58 s | 3.06 s |
| Sender to viewer over the local relay | 0.01 to 0.09 s | not measured separately |

English speech skips translation and is captioned while it is spoken, with an update about every half second.

## Speed

| | |
|---|---|
| Recognition time divided by audio length | 0.25 to 0.45 (8 recordings) |

## Synchronization

The viewer's delay was set to 12 s in Edge, and the time from the start of speech to the caption on screen was measured.

| Sentence | Result | Off by |
|---|---|---|
| 1 (9 s long) | 12.37 s | 0.37 s |
| 2 | 12.00 s | 0.00 s |
| 3 | 12.00 s | 0.00 s |
| 4 | 12.01 s | 0.01 s |

The first sentence was still being translated when its moment came. The reference time has an uncertainty of about 0.1 s.

## Accuracy

Word error rate. Numbers written as words count as errors ("twenty five" against "25").

| Language | Detected automatically | Selected by the speaker |
|---|---|---|
| Polish (215 words) | 19.1% | 18.6% |
| English (265 words) | 15.5% | 10.2% |

Most of the English difference comes from one recording that was detected as Hindi. The sample is small, so treat these as indicative.

## Sounds

Recordings from [ESC-50](https://github.com/karolpiczak/ESC-50), five seconds each. The thresholds were chosen on other recordings from the same set, so these were unseen.

| Sound | Recognized |
|---|---|
| Applause | 8 of 8 |
| Laughter | 8 of 8 |
| Dog barking | 8 of 8 |
| Siren | 8 of 8 |
| Baby crying | 6 of 8 |
| Knocking | 6 of 8 |
| Cough | 5 of 8 |

False alarms:

- 2 of 56 recordings of typing, mouse clicks, footsteps, vacuum cleaners, wind, rain, and breathing (a siren in wind, knocking in footsteps)
- none in the 24 FLEURS speech recordings

In a stream that mixed speech and sounds, the two sounds were placed 0.1 s and 0.3 s before their recordings began. One check takes about 11 ms, every 500 ms.

With sound recognition running, a repeat with 7 Polish sentences gave a p50 of 2.64 s from the end of speech to the English caption.

## Accessibility

`npm run a11y` in Edge: no violations of the automated WCAG 2.2 A and AA rules on the three pages, at 1280 px and 320 px. Every control is reachable by keyboard with a visible focus.

axe cannot judge captions over video. Calculated for the worst case, a video of the opposite brightness behind the see-through background, contrast is at least 10:1 in all three color schemes. WCAG AA asks for 4.5:1.

## Not measured

- Recognition of music and alarms
- Speech recognition in a noisy room with noise suppression off
- Use with a real screen reader

- Word error rate of a second speech model
- Translation quality
- A real microphone and camera, several viewers, or a network other than loopback
