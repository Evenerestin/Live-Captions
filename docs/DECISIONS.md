# Decisions

Each entry gives the context, the decision, and what was rejected.

## 1. A cache-aware streaming model instead of Whisper

**Context.** Whisper transcribes fixed 30-second windows. Showing text while someone speaks means transcribing the same audio again every second.

**Decision.** NVIDIA Nemotron 3.5 ASR (0.6B, int8) through sherpa-onnx. It decodes each 560 ms chunk once and keeps its state, so partial results cost nothing extra. One model covers 40 language variants, detects the language, and adds punctuation. It runs on the CPU faster than real time.

**Rejected.** Whisper base or small, for the reason above. English-only streaming models, because the speaker may use any language.

## 2. The browser publishes the captions, not the backend

**Context.** Captions must line up with the video, and the video is timestamped in the sender's browser.

**Decision.** The backend knows nothing about MoQ. It returns captions timed in audio samples. The sender's page adds the media time of sample 0 and publishes them next to the video, so there is only one clock.

**Rejected.** A MoQ client in Java. It would need clock synchronization between two machines and a protocol implementation that is still changing.

## 3. The standard `transcript` format, with our own renderer

**Context.** `@moq/publish` and `@moq/watch` 0.22 support caption tracks. The library's renderer hides a caption when its speech ends. A translation arrives around or after that moment, and in a browser test one stayed on screen for 0.06 s.

**Decision.** Publish the library's `transcript` format in the catalog, so other MoQ players can read the track. On our viewer page, draw it with a small scheduler that also guarantees time to read. One utterance is one MoQ group, and its revisions are frames in that group.

**Rejected.** Stretching the published end times. It would write wrong timing into the stream, and the right amount depends on each viewer's delay.

## 4. Translate finished sentences only, with a local model

**Context.** Translating half a sentence gives text that keeps changing its meaning.

**Decision.** English speech is captioned while it is spoken. Other languages are translated once the sentence is final, by TranslateGemma 4B in Ollama. It is free, and no speech leaves the machine. A failed or slow translation (over 5 s) is logged and skipped. Captions always appear in the order they were spoken.

**Rejected.** A cloud LLM API: it needs a key and sends speech to a third party. Previous sentences as context: the prompt format this model expects has no place for them. Entry 12 later showed that the model does follow short notes in a different prompt.

## 5. Detecting English from the text

**Context.** English must skip translation. The speech model emits a language tag, but only for some sentences, and sherpa-onnx strips it from the result.

**Decision.** A strict check on frequent words. Any common word of another language rules English out. If English is missed, the only cost is a needless translation.

**Rejected.** The model's tag, because it was missing in two of the three recordings we inspected. A language detection library, because short sentences are its weak spot and only one language matters here.

## 6. Resetting the voice detector after every sentence

**Context.** On a long stream, Silero VAD drifted until it scored quiet speech as silence, and the middle of a sentence was lost.

**Decision.** Reset its state after each utterance and end a sentence after 700 ms of silence. On 24 recordings joined into one stream, the two changes together gave 25 segments instead of 41.

**Rejected.** Silero v5, which missed several times more speech on the same recordings (5.7 s against 1.3 s). A 500 ms pause, which split more sentences.

## 7. Audio timing by sample position

**Context.** Frames can be lost or delayed between the browser and the recognizer.

**Decision.** Every audio message carries the position of its first sample, and caption times are computed only from positions. If the backend falls behind, it drops audio frames. That appears as a gap, so later captions stay in sync.

## 8. Addressing the relay as `127.0.0.1`

**Context.** Browsers resolve `localhost` to IPv6 first, while the relay listens on IPv4 loopback. The QUIC dial failed and the MoQ library silently fell back to WebSocket.

**Decision.** Use the IP address. The relay log shows `transport=webtransport` when it works.

## 9. Sounds on a separate track

**Context.** Captions for deaf viewers describe sounds too. A sound can happen in the middle of a sentence whose translation is seconds away, and entries in a track must start in increasing order.

**Decision.** A second `transcript` track, `sounds/en`. Sounds appear at once and never push a sentence out. Any player can offer them separately.

**Rejected.** One mixed track. Either a sound would wait for the translation, or the translation would be dropped as late.

## 10. A small tagger over a sliding window

**Context.** Sound recognition shares the CPU with speech recognition.

**Decision.** CED-mini (int8, 10 MB) scores the last two seconds every half second, which takes about 11 ms. Related classes, such as giggle and snicker, count together. Music must last for three checks, because short noises often look like it. An ongoing sound is captioned once and repeated every 30 s.

**Rejected.** Captioning all 527 classes: typing would never stop, and breaking glass was mistaken for footsteps and gunfire.

## 11. Noise suppression off in the browser

**Context.** We played three recordings each of applause, laughter, knocking, barking, and sirens through Edge. With noise suppression, one of the three applause recordings was no longer recognized and scored as music. Without it, all three were found.

**Decision.** Turn it off and keep automatic gain and echo cancellation.

**Trade-off.** Viewers hear more background noise. The effect on speech recognition in a noisy room was not measured.

## 12. Retrieving the speaker's notes for each sentence

**Context.** Names are often misheard, and the translation then invents something plausible: "Olama" became "OpenAI" in a caption. The speaker knows these names in advance.

**Decision.** The speaker may paste notes. For every sentence to translate, the backend retrieves matching passages and adds them to the prompt. Two searches run side by side. One compares how words sound, because a misheard name has no meaning a vector could capture. The other compares EmbeddingGemma vectors, which work across languages. The notes stay in memory for one session. If the embedding model is missing or slow, the search by sound still works.

**Trade-off.** The vector search needs a similarity of 0.43. At 0.32 it also got "relay" and "Lagrange" right, but returned unrelated notes. Given one of those, the model turned "my colleague teaches the second lesson" into "hosts the second part of the show". Related and unrelated notes overlap between 0.32 and 0.42, so no threshold separates them. For someone who cannot hear the speaker, a wrong meaning is worse than a less exact term.

**Rejected.** Pasting all notes into every prompt: the prompt has room for about 2,000 tokens, and more unrelated text means more chances to be misled. A vector database: at most 200 passages are compared in memory. A prompt that insists on the notes' wording: it added a guest's name that was never said.
