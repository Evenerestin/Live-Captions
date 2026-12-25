package dev.livecaptions.translate;

import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.ollama.OllamaChatModel;
import dev.livecaptions.config.AppProperties;
import java.time.Duration;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class OllamaTranslator implements Translator {
    private static final Logger log = LoggerFactory.getLogger(OllamaTranslator.class);

    /** The instruction format TranslateGemma was trained on, without a fixed source language. */
    private static final String PROMPT = """
            You are a professional translator into English (en). Your goal is to accurately convey the meaning and \
            nuances of the original text while adhering to English grammar, vocabulary, and cultural sensitivities.
            Produce only the English translation, without any additional explanations or commentary. \
            Please translate the following text into English:


            %s""";

    /** Used only when the speaker's notes say something about the sentence. */
    private static final String PROMPT_WITH_NOTES = """
            Context:
            %s

            Translate the speech below to English. It comes from speech recognition, so names may be misspelled; \
            correct them from the context. Use a term from the context only if it matches what was said. \
            Output only the translation.

            Speech: %s""";

    private final AppProperties.Translation config;
    private final ChatModel model;

    public OllamaTranslator(AppProperties.Translation config) {
        this.config = config;
        this.model = build(config, config.timeout());
    }

    /** Loads the model into memory. The first request after a cold start can take over a minute. */
    public void warmUp() {
        long started = System.nanoTime();
        try {
            build(config, config.warmupTimeout()).chat(UserMessage.from(PROMPT.formatted("Dzień dobry.")));
            log.info("Translation model {} ready after {} ms", config.model(), (System.nanoTime() - started) / 1_000_000);
        } catch (RuntimeException e) {
            log.warn("Translation model {} is not available: {}", config.model(), e.toString());
        }
    }

    @Override
    public String toEnglish(String text) {
        return ask(PROMPT.formatted(text));
    }

    @Override
    public String toEnglish(String text, List<String> notes) {
        return notes.isEmpty() ? toEnglish(text) : ask(PROMPT_WITH_NOTES.formatted("- " + String.join("\n- ", notes), text));
    }

    private String ask(String prompt) {
        return model.chat(UserMessage.from(prompt)).aiMessage().text().strip();
    }

    private static ChatModel build(AppProperties.Translation config, Duration timeout) {
        return OllamaChatModel.builder()
                .baseUrl(config.baseUrl())
                .modelName(config.model())
                .temperature(0.0)
                .numCtx(2048)
                .numPredict(256)
                .timeout(timeout)
                .maxRetries(0)
                .build();
    }
}
