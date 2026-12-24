package dev.livecaptions.pipeline;

import static org.assertj.core.api.Assertions.assertThat;

import dev.livecaptions.asr.SpeechRecognizer;
import dev.livecaptions.asr.VoiceActivity;
import dev.livecaptions.model.Caption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class SpeechPipelineTest {
    private final List<Caption> captions = new ArrayList<>();
    private int openUtterances;
    private boolean vadClosed;
    private int vadResets;
    private long position;

    private final SpeechPipeline pipeline =
            new SpeechPipeline(new LoudnessVad(), new CountingRecognizer(), "auto", captions::add);

    @Test
    void emitsPartialsThenOneFinalWithTheSameId() {
        send(1000, 0f);
        send(2000, 1f);
        send(1000, 0f);

        assertThat(captions).hasSizeGreaterThan(2);
        assertThat(captions).extracting(Caption::id).containsOnly(0L);
        assertThat(captions.subList(0, captions.size() - 1)).noneMatch(Caption::isFinal);
        assertThat(captions.getLast().isFinal()).isTrue();
        assertThat(captions.getLast().start()).isBetween(960L, 1040L);
        assertThat(captions.getLast().end()).isBetween(2960L, 3040L);
    }

    @Test
    void numbersSentencesInOrder() {
        for (int i = 0; i < 2; i++) {
            send(1000, 1f);
            send(1000, 0f);
        }
        assertThat(finals()).extracting(Caption::id).containsExactly(0L, 1L);
        assertThat(vadResets).as("detector state is cleared after each sentence").isEqualTo(2);
    }

    @Test
    void finishCompletesTheSentenceInProgress() {
        send(1000, 1f);
        assertThat(finals()).isEmpty();
        pipeline.finish();
        assertThat(finals()).hasSize(1);
        assertThat(openUtterances).isZero();
    }

    @Test
    void longGapEndsTheSentenceAndKeepsLaterTimesCorrect() {
        send(1000, 1f);
        position += AudioClock.samples(5000);
        send(1000, 1f);
        pipeline.finish();

        assertThat(finals()).hasSize(2);
        assertThat(finals().get(0).end()).isBetween(960L, 1000L);
        assertThat(finals().get(1).start()).isBetween(6000L, 6040L);
    }

    @Test
    void shortGapIsPaddedWithinTheSentence() {
        send(1000, 1f);
        position += AudioClock.samples(200);
        send(1000, 1f);
        pipeline.finish();

        assertThat(finals()).hasSize(1);
        assertThat(finals().getFirst().end()).isBetween(2160L, 2200L);
    }

    @Test
    void repeatedAudioIsIgnored() {
        send(1000, 1f);
        int before = captions.size();
        pipeline.accept(0, new float[1600]);
        assertThat(captions).hasSize(before);
    }

    @Test
    void closeReleasesNativeResources() {
        send(1000, 1f);
        assertThat(openUtterances).isEqualTo(1);
        pipeline.close();
        assertThat(openUtterances).isZero();
        assertThat(vadClosed).isTrue();
    }

    private List<Caption> finals() {
        return captions.stream().filter(Caption::isFinal).toList();
    }

    /** Sends audio in 100 ms frames, as the browser does. */
    private void send(int millis, float level) {
        for (int sent = 0; sent < millis; sent += 100) {
            float[] frame = new float[1600];
            Arrays.fill(frame, level);
            pipeline.accept(position, frame);
            position += frame.length;
        }
    }

    private final class LoudnessVad implements VoiceActivity {
        @Override
        public float probability(float[] window) {
            return window[window.length / 2];
        }

        @Override
        public void reset() {
            vadResets++;
        }

        @Override
        public void close() {
            vadClosed = true;
        }
    }

    /** "Recognizes" one word per half second of audio. */
    private final class CountingRecognizer implements SpeechRecognizer {
        @Override
        public Utterance begin(String language) {
            openUtterances++;
            return new Utterance() {
                private int samples;

                @Override
                public String accept(float[] audio) {
                    samples += audio.length;
                    return "word ".repeat(samples / 8000).strip();
                }

                @Override
                public String finish() {
                    return accept(new float[8000]);
                }

                @Override
                public void close() {
                    openUtterances--;
                }
            };
        }
    }
}
