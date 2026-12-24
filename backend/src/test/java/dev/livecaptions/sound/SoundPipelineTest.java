package dev.livecaptions.sound;

import static org.assertj.core.api.Assertions.assertThat;

import dev.livecaptions.model.Caption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SoundPipelineTest {
    private final List<Caption> captions = new ArrayList<>();
    private Map<String, Float> scores = Map.of();
    private int classified;
    private final SoundPipeline pipeline = new SoundPipeline(samples -> {
        classified++;
        return scores;
    }, captions::add);
    private long position;

    @Test
    void captionsASoundOnceWhileItLasts() {
        play(5, Map.of("Clapping", 0.8f));

        assertThat(captions).singleElement().satisfies(caption -> {
            assertThat(caption.text()).isEqualTo("[applause]");
            assertThat(caption.kind()).isEqualTo(Caption.Kind.SOUND);
            assertThat(caption.isFinal()).isTrue();
            assertThat(caption.start()).isEqualTo(1000);
            assertThat(caption.end()).isEqualTo(2000);
        });
    }

    @Test
    void captionsItAgainAfterAPause() {
        play(3, Map.of("Applause", 0.8f));
        play(1, Map.of());
        play(1, Map.of("Applause", 0.8f));
        assertThat(captions).hasSize(1);

        play(4, Map.of());
        play(1, Map.of("Applause", 0.8f));
        assertThat(captions).hasSize(2);
        assertThat(captions).extracting(Caption::id).containsExactly(0L, 1L);
    }

    @Test
    void remindsOfASoundThatGoesOn() {
        play(40, Map.of("Music", 0.9f));
        assertThat(captions).hasSize(2);
    }

    @Test
    void addsUpRelatedClasses() {
        play(3, Map.of("Snicker", 0.25f, "Giggle", 0.25f));
        assertThat(captions).isEmpty();
        play(3, Map.of("Snicker", 0.25f, "Giggle", 0.25f, "Laughter", 0.25f));
        assertThat(captions).extracting(Caption::text).containsExactly("[laughter]");
    }

    @Test
    void doesNotTakeAShortNoiseForMusic() {
        play(2.5, Map.of("Music", 0.9f));
        play(3, Map.of());
        assertThat(captions).isEmpty();
    }

    @Test
    void startsSimultaneousSoundsInIncreasingOrder() {
        play(4, Map.of("Applause", 0.9f, "Laughter", 0.9f, "Music", 0.9f));
        assertThat(captions).hasSize(3);
        assertThat(captions).extracting(Caption::start).isSorted().doesNotHaveDuplicates();
    }

    @Test
    void skipsSilence() {
        pipeline.accept(0, new float[SoundPipeline.WINDOW * 3]);
        assertThat(classified).isZero();
    }

    @Test
    void doesNotJudgeAcrossAGap() {
        play(1.5, Map.of("Applause", 0.9f));
        position += 16_000;
        play(1.5, Map.of("Applause", 0.9f));
        assertThat(captions).isEmpty();
        play(0.5, Map.of("Applause", 0.9f));
        assertThat(captions).singleElement().extracting(Caption::end).isEqualTo(4500L);
    }

    /** Sends audible audio in 100 ms frames, scored the same way throughout. */
    private void play(double seconds, Map<String, Float> scored) {
        scores = scored;
        for (int i = 0; i < Math.round(seconds * 10); i++) {
            var frame = new float[1600];
            Arrays.fill(frame, 0.1f);
            pipeline.accept(position, frame);
            position += frame.length;
        }
    }
}
