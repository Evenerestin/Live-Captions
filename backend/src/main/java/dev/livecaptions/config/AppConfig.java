package dev.livecaptions.config;

import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.ollama.OllamaEmbeddingModel;
import dev.livecaptions.asr.NemotronRecognizer;
import dev.livecaptions.asr.SileroVoiceActivity;
import dev.livecaptions.asr.SpeechRecognizer;
import dev.livecaptions.notes.SpeakerNotes;
import dev.livecaptions.sound.CedClassifier;
import dev.livecaptions.sound.SoundClassifier;
import dev.livecaptions.translate.DisabledTranslator;
import dev.livecaptions.translate.OllamaTranslator;
import dev.livecaptions.translate.Translator;
import dev.livecaptions.ws.AudioSocketHandler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableWebSocket
class AppConfig {
    private static final Logger log = LoggerFactory.getLogger(AppConfig.class);

    @Bean(destroyMethod = "close")
    NemotronRecognizer speechRecognizer(AppProperties properties) {
        return new NemotronRecognizer(Path.of(properties.asr().modelDir()), properties.asr().threads());
    }

    /** Spring closes the model on shutdown through its inferred {@code close} method. */
    @Bean
    SoundClassifier soundClassifier(AppProperties properties) {
        var sounds = properties.sounds();
        return sounds.enabled() ? new CedClassifier(Path.of(sounds.modelDir())) : samples -> Map.of();
    }

    @Bean
    Translator translator(AppProperties properties) {
        if (!properties.translation().enabled()) {
            return new DisabledTranslator();
        }
        var translator = new OllamaTranslator(properties.translation());
        Thread.ofVirtual().name("translate-warmup").start(() -> {
            translator.warmUp();
            warmUpEmbeddings(properties);
        });
        return translator;
    }

    @Bean
    AudioSocketHandler audioSocketHandler(
            AppProperties properties,
            SpeechRecognizer recognizer,
            SoundClassifier sounds,
            Translator translator,
            JsonMapper mapper) {
        String vadModel = properties.asr().vadModel();
        if (!Files.isRegularFile(Path.of(vadModel))) {
            throw new IllegalStateException("VAD model missing: " + vadModel + ". Run scripts/setup.ps1.");
        }
        return new AudioSocketHandler(
                properties, recognizer, () -> new SileroVoiceActivity(vadModel), sounds, translator,
                notes -> new SpeakerNotes(
                        notes,
                        embeddings(properties, properties.notes().indexTimeout()),
                        embeddings(properties, properties.notes().timeout()),
                        properties.notes().minScore()),
                mapper);
    }

    /** Loading the model took 32 s in a test, far longer than a sentence may wait. */
    private static void warmUpEmbeddings(AppProperties properties) {
        long started = System.nanoTime();
        try {
            embeddings(properties, properties.notes().indexTimeout()).embed("Hello.");
            log.info("Embedding model ready after {} ms", (System.nanoTime() - started) / 1_000_000);
        } catch (RuntimeException e) {
            log.warn("Embedding model is not available, notes will be searched by sound only: {}", e.toString());
        }
    }

    private static EmbeddingModel embeddings(AppProperties properties, Duration timeout) {
        return OllamaEmbeddingModel.builder()
                .baseUrl(properties.translation().baseUrl())
                .modelName(properties.notes().embeddingModel())
                .timeout(timeout)
                .maxRetries(0)
                .build();
    }

    @Bean
    WebSocketConfigurer webSocketConfigurer(AudioSocketHandler handler, AppProperties properties) {
        return (WebSocketHandlerRegistry registry) -> registry.addHandler(handler, "/ws/audio")
                .setAllowedOrigins(properties.allowedOrigins().toArray(String[]::new));
    }
}
