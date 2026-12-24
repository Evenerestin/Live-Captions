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

## Not measured

- Word error rate of a second speech model
- Translation quality
- A real microphone and camera, several viewers, or a network other than loopback
