package dev.livecaptions.pipeline;

import static org.assertj.core.api.Assertions.assertThat;

import dev.livecaptions.model.Caption;
import dev.livecaptions.translate.DisabledTranslator;
import dev.livecaptions.translate.Translator;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(10)
class EnglishStageTest {
    private static final String ENGLISH = "this is the first sentence of the demo";
    private static final String POLISH = "to jest pierwsze zdanie";

    private final List<Caption> output = new CopyOnWriteArrayList<>();

    @Test
    void englishPassesThroughWhileItIsSpoken() {
        try (var stage = stage(text -> { throw new AssertionError("must not translate"); }, 8)) {
            stage.accept(caption(0, "this is the first", false));
            stage.accept(caption(0, ENGLISH, true));
        }
        assertThat(output).extracting(Caption::isFinal).containsExactly(false, true);
        assertThat(output).extracting(Caption::kind).containsOnly(Caption.Kind.ENGLISH);
    }

    @Test
    void otherLanguagesAreTranslatedOnlyWhenFinal() {
        try (var stage = stage(text -> "EN:" + text, 8)) {
            stage.accept(caption(3, "to jest", false));
            stage.accept(caption(3, POLISH, true));
            stage.drain(Duration.ofSeconds(5));
        }
        assertThat(output).containsExactly(new Caption(3, Caption.Kind.ENGLISH, 0, 1000, "EN:" + POLISH, true));
    }

    @Test
    void englishWaitsForAnEarlierTranslation() {
        var release = new CountDownLatch(1);
        try (var stage = stage(text -> { await(release); return "translated"; }, 8)) {
            stage.accept(caption(0, POLISH, true));
            stage.accept(caption(1, ENGLISH, false));
            stage.accept(caption(1, ENGLISH, true));
            assertThat(output).isEmpty();
            release.countDown();
            stage.drain(Duration.ofSeconds(5));
        }
        assertThat(output).extracting(Caption::id).containsExactly(0L, 1L);
    }

    @Test
    void failedTranslationDoesNotAffectTheNextOne() {
        try (var stage = stage(text -> {
            if (text.equals("błąd")) {
                throw new IllegalStateException("timeout");
            }
            return "ok";
        }, 8)) {
            stage.accept(caption(0, "błąd", true));
            stage.accept(caption(1, POLISH, true));
            stage.drain(Duration.ofSeconds(5));
        }
        assertThat(output).extracting(Caption::id).containsExactly(1L);
    }

    @Test
    void fullQueueDropsInsteadOfBlocking() {
        var release = new CountDownLatch(1);
        try (var stage = stage(text -> { await(release); return "ok"; }, 1)) {
            for (int id = 0; id < 5; id++) {
                stage.accept(caption(id, POLISH, true));
            }
            release.countDown();
            stage.drain(Duration.ofSeconds(5));
        }
        assertThat(output).extracting(Caption::id).containsExactly(0L, 1L);
    }

    @Test
    void disabledTranslationStillCaptionsEnglish() {
        try (var stage = stage(new DisabledTranslator(), 8)) {
            stage.accept(caption(0, POLISH, true));
            stage.accept(caption(1, ENGLISH, true));
            stage.drain(Duration.ofSeconds(5));
        }
        assertThat(output).extracting(Caption::id).containsExactly(1L);
    }

    private EnglishStage stage(Translator translator, int queue) {
        return new EnglishStage(translator, queue, output::add);
    }

    private static Caption caption(long id, String text, boolean isFinal) {
        return new Caption(id, Caption.Kind.SOURCE, 0, 1000, text, isFinal);
    }

    private static void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
