package dev.livecaptions.ws;

import dev.livecaptions.asr.SpeechRecognizer;
import dev.livecaptions.asr.VoiceActivity;
import dev.livecaptions.config.AppProperties;
import dev.livecaptions.model.Caption;
import dev.livecaptions.notes.SpeakerNotes;
import dev.livecaptions.pipeline.EnglishStage;
import dev.livecaptions.pipeline.SpeechPipeline;
import dev.livecaptions.sound.SoundClassifier;
import dev.livecaptions.sound.SoundPipeline;
import dev.livecaptions.translate.Translator;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import tools.jackson.databind.json.JsonMapper;

public class AudioSocketHandler extends AbstractWebSocketHandler {
    private static final Logger log = LoggerFactory.getLogger(AudioSocketHandler.class);
    private static final int SEND_TIMEOUT_MS = 5_000;
    private static final int SEND_BUFFER_BYTES = 256 * 1024;
    /** Room for the longest notes in any script. */
    private static final int MAX_TEXT_BYTES = 4 * ClientMessage.MAX_NOTES + 4096;

    private final AppProperties properties;
    private final SpeechRecognizer recognizer;
    private final Supplier<VoiceActivity> voiceActivity;
    private final SoundClassifier soundClassifier;
    private final Translator translator;
    private final Function<String, SpeakerNotes> notesFactory;
    private final JsonMapper mapper;
    private final Semaphore slots;
    private final Map<String, CaptionSession> sessions = new ConcurrentHashMap<>();

    public AudioSocketHandler(
            AppProperties properties,
            SpeechRecognizer recognizer,
            Supplier<VoiceActivity> voiceActivity,
            SoundClassifier soundClassifier,
            Translator translator,
            Function<String, SpeakerNotes> notesFactory,
            JsonMapper mapper) {
        this.properties = properties;
        this.recognizer = recognizer;
        this.voiceActivity = voiceActivity;
        this.soundClassifier = soundClassifier;
        this.translator = translator;
        this.notesFactory = notesFactory;
        this.mapper = mapper;
        this.slots = new Semaphore(properties.maxSessions());
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession socket) {
        socket.setBinaryMessageSizeLimit(AudioFrame.MAX_BYTES + 1);
        socket.setTextMessageSizeLimit(MAX_TEXT_BYTES);
    }

    @Override
    protected void handleTextMessage(WebSocketSession socket, TextMessage message) throws IOException {
        try {
            switch (ClientMessage.parse(message.getPayload(), mapper)) {
                case ClientMessage.Start start -> start(socket, start);
                case ClientMessage.Stop() -> require(socket).stop();
            }
        } catch (ProtocolException e) {
            reject(socket, e);
        }
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession socket, BinaryMessage message) throws IOException {
        try {
            require(socket).accept(AudioFrame.parse(message.getPayload()));
        } catch (ProtocolException e) {
            reject(socket, e);
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
        CaptionSession session = sessions.remove(socket.getId());
        if (session != null) {
            session.abort();
        }
    }

    private void start(WebSocketSession socket, ClientMessage.Start start) {
        if (sessions.containsKey(socket.getId())) {
            throw new ProtocolException("already_started", "The session has already started");
        }
        if (!slots.tryAcquire()) {
            throw new ProtocolException("busy", "The server is already captioning the maximum number of streams");
        }
        try {
            var out = new ConcurrentWebSocketSessionDecorator(socket, SEND_TIMEOUT_MS, SEND_BUFFER_BYTES);
            Consumer<Caption> send = caption -> {
                CaptionSession.logCaption(caption);
                send(out, caption);
            };
            var english = new EnglishStage(translatorFor(start.notes()), properties.translation().queueSentences(), send);
            var pipeline = new SpeechPipeline(voiceActivity.get(), recognizer, start.language(), caption -> {
                send.accept(caption);
                english.accept(caption);
            });
            sessions.put(socket.getId(), new CaptionSession(
                    socket.getId().substring(0, 8),
                    properties.asr().queueFrames(),
                    pipeline,
                    english,
                    new SoundPipeline(soundClassifier, send),
                    () -> {
                        slots.release();
                        close(out, CloseStatus.NORMAL);
                    }));
            log.info("Caption session started, language {}", start.language());
        } catch (RuntimeException e) {
            slots.release();
            throw e;
        }
    }

    private Translator translatorFor(String text) {
        if (text.isBlank() || !properties.translation().enabled()) {
            return translator;
        }
        SpeakerNotes notes = notesFactory.apply(text);
        // Captions start at once; until the vectors are ready, names are found by sound only.
        Thread.ofVirtual().name("notes-index").start(notes::index);
        return sentence -> translator.toEnglish(sentence, notes.find(sentence));
    }

    private CaptionSession require(WebSocketSession socket) {
        CaptionSession session = sessions.get(socket.getId());
        if (session == null) {
            throw new ProtocolException("not_started", "Send a start message first");
        }
        return session;
    }

    private void send(WebSocketSession socket, Caption caption) {
        var message = new LinkedHashMap<String, Object>();
        message.put("type", "caption");
        message.put("id", caption.id());
        message.put("kind", caption.kind().name().toLowerCase(Locale.ROOT));
        message.put("start", caption.start());
        message.put("end", caption.end());
        message.put("text", caption.text());
        message.put("final", caption.isFinal());
        try {
            if (socket.isOpen()) {
                socket.sendMessage(new TextMessage(mapper.writeValueAsString(message)));
            }
        } catch (IOException | IllegalStateException e) {
            log.debug("Client went away while sending a caption", e);
        }
    }

    private void reject(WebSocketSession socket, ProtocolException e) throws IOException {
        log.warn("Closing connection: {} ({})", e.getMessage(), e.code());
        var message = Map.of("type", "error", "code", e.code(), "message", e.getMessage());
        socket.sendMessage(new TextMessage(mapper.writeValueAsString(message)));
        socket.close(CloseStatus.POLICY_VIOLATION);
    }

    private static void close(WebSocketSession socket, CloseStatus status) {
        try {
            socket.close(status);
        } catch (IOException e) {
            log.debug("Closing the socket failed", e);
        }
    }
}
