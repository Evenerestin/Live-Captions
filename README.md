# Live Captions

Speak any supported language into your camera, and viewers get English captions on the live video, including sounds such as `[applause]` for people who cannot hear them. All the AI runs on your own machine.

## Demo

[![A Polish talk with English captions on the viewer page](docs/media/demo.gif)](docs/media/demo.mp4)

[Watch the demo with sound](docs/media/demo.mp4) (27 s). The speaker is an illustration with a synthetic Polish voice; the captions come from the running app. The laptop was busy during the recording, so the delay is set to 9 s and the original speech was added to the video afterwards.

### Screenshots

| Viewer: captions, sounds, and transcript | Caption settings: larger, yellow on black |
|---|---|
| ![Viewer page with a laughter caption on the video and a transcript next to it](docs/media/viewer.png) | ![Viewer page with caption settings open and large yellow captions](docs/media/caption-settings.png) |

| Sender: camera preview and notes for the stream | Viewer on a phone-sized screen |
|---|---|
| <img src="docs/media/sender.png" alt="Sender page with the camera preview, language choice, and notes with names and terms" width="520"> | <img src="docs/media/phone.png" alt="Viewer page on a narrow screen with a caption on the video" width="280"> |

## Run it

You need Windows 10 or 11 (x64), [Node.js 24](https://nodejs.org), Edge or Chrome, and about 10 GB of free disk space. Everything else is downloaded into the project folder. Nothing is installed system-wide, and no API keys are needed.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\setup.ps1   # once, downloads about 6 GB
powershell -ExecutionPolicy Bypass -File scripts\start.ps1   # Ctrl+C stops everything
```

If you closed the window instead, `scripts\stop.ps1` stops what is left.

1. On the sender page, press **Start streaming** and allow the camera and microphone.
2. Press **Open the viewer page**. Captions appear as you speak. Use headphones if you unmute it.
3. Move the **Delay** slider: a short delay stays close to live, a long one lines captions up with the speaker.

4. Before you start, you can add names and terms under **Notes for this stream**. They help spell them right when your speech is translated.
5. Clap or laugh, and `[applause]` or `[laughter]` appears. **Caption settings** changes how captions look.

To change ports, models, or the number of threads, copy `.env.example` to `.env`.

<details>
<summary>Tests</summary>

The tests need no models, network, or camera.

```powershell
cd backend; .\mvnw.cmd test    # needs JAVA_HOME, for example ..\.tools\jdk
cd web; npm test
cd web; npm run a11y          # accessibility checks, needs Edge or Chrome
cd web; npm run viewers -- speech.wav   # delivery to 1, 5, and 20 viewers, needs the running app
```

</details>

## How it works

```mermaid
%%{init: {"themeVariables": {"fontSize": "18px"}, "flowchart": {"nodeSpacing": 40, "rankSpacing": 40}}}%%
flowchart TB
    subgraph capture ["Sender's browser: capture"]
        notes["📝 Speaker's notes"]
        cam["🎥 Camera and microphone"]
    end
    subgraph backend ["Java backend"]
        vad["Voice detection"] --> asr["Streaming recognition"] --> en{"English?"}
        en -- no --> find["Search the speaker's notes"] --> llm["Local LLM translation"]
        snd["Sound recognition"]
    end
    subgraph publish ["Sender's browser: publish"]
        pub["Caption publisher"]
        enc["Encoder"]
    end
    relay(["📡 MoQ relay"])
    viewer["👀 Viewer's browser"]

    notes --> find
    cam -- 16 kHz audio over WebSocket --> vad
    cam --> snd --> pub
    cam --> enc
    en -- yes --> pub
    llm --> pub
    pub -- captions/en and sounds/en --> relay
    enc -- video and audio --> relay
    relay -- WebTransport --> viewer

    classDef browser fill:#2563eb,stroke:#93c5fd,stroke-width:2px,color:#ffffff
    classDef speech fill:#7c3aed,stroke:#c4b5fd,stroke-width:2px,color:#ffffff
    classDef decision fill:#fbbf24,stroke:#b45309,stroke-width:2px,color:#1f2937
    classDef translation fill:#be185d,stroke:#f9a8d4,stroke-width:2px,color:#ffffff
    classDef network fill:#c2410c,stroke:#fdba74,stroke-width:2px,color:#ffffff
    classDef audience fill:#047857,stroke:#6ee7b7,stroke-width:2px,color:#ffffff
    class cam,enc,pub browser
    class vad,asr,snd speech
    class en decision
    class notes,find,llm translation
    class relay network
    class viewer audience
    style capture fill:#3b82f61a,stroke:#3b82f6,stroke-width:2px
    style backend fill:#8b5cf61a,stroke:#8b5cf6,stroke-width:2px
    style publish fill:#3b82f61a,stroke:#3b82f6,stroke-width:2px
```

- **Streaming.** Video, audio, and captions are tracks of one [Media over QUIC](https://doc.moq.dev) broadcast. A sentence is one MoQ group and its revisions are frames, so a viewer who joins late starts from the newest sentence.
- **AI.** Nemotron 3.5 ASR recognizes 40 language variants on the CPU, updating the text every 560 ms. TranslateGemma 4B translates finished sentences through LangChain4j and Ollama. CED-mini names sounds on the same audio, for about 2% of one CPU core.
- **Context-aware captions (RAG).** Before a sentence is translated, the backend searches the speaker's notes and adds up to five matching passages to the prompt. It searches by sound, for names that were misheard ("Olama" finds "Ollama"), and by meaning, with EmbeddingGemma vectors that work across languages. If nothing matches, the prompt stays as it was.
- **Timing.** Captions are timed in audio samples and placed on the video's clock by the sender's page. The system clock is never used.
- **Overload.** Every queue has a limit. Recognition runs on its own thread, translation cannot block it, and dropped audio is logged without shifting later captions.

## Accessibility

Built for viewers who are deaf or hard of hearing, and usable without a mouse or without seeing the screen.

- **Sounds, not only speech.** Applause, laughter, music, coughing, knocking, barking, crying, sirens, and alarms are captioned on their own track, so they show up even while someone talks.
- **Captions the viewer controls.** Size, colors, background, position, and sounds on or off, remembered in the browser. Captions stay visible in full screen.
- **A live transcript** next to the video, with times and a download, for anyone who needs longer to read. It stays in the viewer's browser.
- **Keyboard and screen reader.** Every control has a name and a visible focus. Reading new lines aloud is opt-in, so a screen reader does not talk over the stream.

`npm run a11y` checks every page against the automated WCAG 2.2 A and AA rules, reaching controls by keyboard, and reflow at 320 px. Automated rules cover only part of WCAG, and no one has tested the pages with a screen reader yet, so this is not a claim of full conformance.

| Part | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4, sherpa-onnx, Silero VAD, CED-mini, LangChain4j |
| Web | TypeScript, Vite, no UI framework |
| Streaming | moq-relay 0.22.4, `@moq/publish` and `@moq/watch` 0.22.1 |

## Decisions and trade-offs

- **A streaming model instead of Whisper.** Whisper would have to transcribe the same audio again every second to show text during speech.
- **Translation waits for the end of the sentence.** This costs about 2.6 s, but the text does not keep changing its meaning.
- **The browser publishes the captions.** The backend stays independent of MoQ, and there is one clock instead of two.
- **Our own caption renderer.** The library's hides a caption when the speech ends, which is when a translation arrives.
- **Notes are matched strictly.** A looser vector search found more terms, but also notes that changed what a sentence said.
- **Noise suppression is off.** Browsers treat applause as noise. The price is that viewers hear more of the room.

[docs/DECISIONS.md](docs/DECISIONS.md) has the full reasoning, including what was rejected.

## Measurements

On a laptop with a Ryzen 5 5600H and an RTX 3050 (4 GB):

| | p50 | p95 |
|---|---|---|
| End of speech to transcript | 0.95 s | 1.05 s |
| End of speech to English caption, translated | 2.58 s | 3.06 s |

With 50 viewers on the same laptop, every caption arrived, 43 ms (p50) after it was published. Speech is recognized and translated once for the whole audience.

Translation quality was scored in six languages, once from speech and once from the exact written text. Recognition errors cost 3 to 8 of 100 chrF points, so better recognition would help captions in every tested language.

With the speaker's notes, 15 of 20 names in synthetic Polish speech were right in the English captions, against 11 without them, with no measurable extra delay. The gain came from the search by sound; the vectors added nothing at the strict setting.

Applause, laughter, barking, and sirens were each recognized in 8 of 8 unseen recordings, with a wrong sound in 2 of 56 recordings of other noises.

Recognition takes 0.25 to 0.45 of the audio's length. [docs/MEASUREMENTS.md](docs/MEASUREMENTS.md) covers the method, accuracy, translation quality, and synchronization.

## Limitations

- It is a local demo: the relay has no authentication and all services listen on loopback only.
- Automatic language detection can be wrong. Selecting the language on the sender page is more accurate.
- A misheard word becomes a fluent but wrong English sentence, and nothing marks it as doubtful.
- Notes help only speech that is translated. English speech is captioned as it was heard. The search by sound works for languages in Latin script.
- A long sentence needs a long delay to stay in sync, because its translation starts only when it ends.
- Coughing, crying, and knocking are sometimes missed (5 to 6 of 8). Sound names are in English only.
- Translation competes for memory on a 4 GB GPU. On a cold start, the first one can take over a minute.
- The scripts are for Windows. Firefox and Safari are untested.

## License

MIT for this project. Downloaded models and tools have their own licenses.
