package dev.livecaptions.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("captions")
public record AppProperties(
        List<String> allowedOrigins, int maxSessions, Asr asr, Sounds sounds, Translation translation, Notes notes) {

    /** @param queueFrames audio frames (about 100 ms each) buffered per session before new ones are dropped */
    public record Asr(String modelDir, String vadModel, int threads, int queueFrames) {}

    public record Sounds(boolean enabled, String modelDir) {}

    /** @param queueSentences finished sentences that may wait for the translator */
    public record Translation(
            boolean enabled, String baseUrl, String model, Duration timeout, Duration warmupTimeout, int queueSentences) {}

    /**
     * @param timeout limit for one search, after which the sentence is translated with what was found by sound
     * @param minScore cosine similarity a passage needs to count as related
     */
    public record Notes(String embeddingModel, Duration timeout, Duration indexTimeout, double minScore) {}
}
