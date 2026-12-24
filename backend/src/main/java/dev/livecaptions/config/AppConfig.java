package dev.livecaptions.config;

import dev.livecaptions.asr.NemotronRecognizer;
import dev.livecaptions.asr.SileroVoiceActivity;
import dev.livecaptions.asr.SpeechRecognizer;
import dev.livecaptions.sound.CedClassifier;
import dev.livecaptions.sound.SoundClassifier;
import dev.livecaptions.translate.DisabledTranslator;
import dev.livecaptions.translate.OllamaTranslator;
import dev.livecaptions.translate.Translator;
import dev.livecaptions.ws.AudioSocketHandler;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import tools.jackson.databind.json.JsonMapper;

@Configuration
@EnableWebSocket
class AppConfig {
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
        Thread.ofVirtual().name("translate-warmup").start(translator::warmUp);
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
                properties, recognizer, () -> new SileroVoiceActivity(vadModel), sounds, translator, mapper);
    }

    @Bean
    WebSocketConfigurer webSocketConfigurer(AudioSocketHandler handler, AppProperties properties) {
        return (WebSocketHandlerRegistry registry) -> registry.addHandler(handler, "/ws/audio")
                .setAllowedOrigins(properties.allowedOrigins().toArray(String[]::new));
    }
}
