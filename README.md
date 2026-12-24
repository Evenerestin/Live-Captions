# Live Captions

Speak any supported language into your camera, and viewers get English captions on the live video, with speech recognition and translation running entirely on your own machine.

## Demo

_Recording to be added._

## Run it

You need Windows 10 or 11 (x64), [Node.js 24](https://nodejs.org), Edge or Chrome, and about 10 GB of free disk space. Everything else is downloaded into the project folder. Nothing is installed system-wide, and no API keys are needed.

```powershell
powershell -ExecutionPolicy Bypass -File scripts\setup.ps1   # once, downloads about 6 GB
powershell -ExecutionPolicy Bypass -File scripts\start.ps1   # Ctrl+C stops everything
```

1. On the sender page, press **Start streaming** and allow the camera and microphone.
2. Press **Open the viewer page**. Captions appear as you speak. Use headphones if you unmute it.
3. Move the **Delay** slider: a short delay stays close to live, a long one lines captions up with the speaker.

To change ports, models, or the number of threads, copy `.env.example` to `.env`.

<details>
<summary>Tests</summary>

The tests need no models, network, or camera.

```powershell
cd backend; .\mvnw.cmd test    # needs JAVA_HOME, for example ..\.tools\jdk
cd web; npm test
```

</details>

## How it works

```mermaid
flowchart LR
    subgraph sender [Sender's browser]
        cam[Camera and microphone] --> enc[Encoder]
        pub[Caption publisher]
    end
    subgraph backend [Java backend]
        vad[Voice detection] --> asr[Streaming recognition] --> en{English?}
        en -- no --> llm[Local LLM translation]
    end
    cam -- 16 kHz audio over WebSocket --> vad
    en -- yes --> pub
    llm --> pub
    enc -- video and audio --> relay[MoQ relay]
    pub -- captions/en --> relay
    relay -- WebTransport --> viewer[Viewer's browser]
```

- **Streaming.** Video, audio, and captions are tracks of one [Media over QUIC](https://doc.moq.dev) broadcast. A sentence is one MoQ group and its revisions are frames, so a viewer who joins late starts from the newest sentence.
- **AI.** Nemotron 3.5 ASR recognizes 40 language variants on the CPU, updating the text every 560 ms. TranslateGemma 4B translates finished sentences through LangChain4j and Ollama.
- **Timing.** Captions are timed in audio samples and placed on the video's clock by the sender's page. The system clock is never used.
- **Overload.** Every queue has a limit. Recognition runs on its own thread, translation cannot block it, and dropped audio is logged without shifting later captions.

| Part | Technology |
|---|---|
| Backend | Java 21, Spring Boot 4, sherpa-onnx, Silero VAD, LangChain4j |
| Web | TypeScript, Vite, no UI framework |
| Streaming | moq-relay 0.22.4, `@moq/publish` and `@moq/watch` 0.22.1 |

## Decisions and trade-offs

- **A streaming model instead of Whisper.** Whisper would have to transcribe the same audio again every second to show text during speech.
- **Translation waits for the end of the sentence.** This costs about 2.6 s, but the text does not keep changing its meaning.
- **The browser publishes the captions.** The backend stays independent of MoQ, and there is one clock instead of two.
- **Our own caption renderer.** The library's hides a caption when the speech ends, which is when a translation arrives.

[docs/DECISIONS.md](docs/DECISIONS.md) has the full reasoning, including what was rejected.

## Measurements

On a laptop with a Ryzen 5 5600H and an RTX 3050 (4 GB):

| | p50 | p95 |
|---|---|---|
| End of speech to transcript | 0.95 s | 1.05 s |
| End of speech to English caption, translated | 2.58 s | 3.06 s |

Recognition takes 0.25 to 0.45 of the audio's length. [docs/MEASUREMENTS.md](docs/MEASUREMENTS.md) covers the method, accuracy, and synchronization.

## Limitations

- It is a local demo: the relay has no authentication and all services listen on loopback only.
- Automatic language detection can be wrong. Selecting the language on the sender page is more accurate.
- A long sentence needs a long delay to stay in sync, because its translation starts only when it ends.
- Translation competes for memory on a 4 GB GPU. On a cold start, the first one can take over a minute.
- The scripts are for Windows. Firefox and Safari are untested.

## License

MIT for this project. Downloaded models and tools have their own licenses.
