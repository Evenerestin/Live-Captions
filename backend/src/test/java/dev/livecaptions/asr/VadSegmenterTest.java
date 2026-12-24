package dev.livecaptions.asr;

import static org.assertj.core.api.Assertions.assertThat;

import dev.livecaptions.asr.VadSegmenter.Event;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class VadSegmenterTest {
    private final VadSegmenter segmenter = new VadSegmenter();
    private final List<Event> boundaries = new ArrayList<>();
    private long position;

    @Test
    void silenceProducesNoBoundaries() {
        feed(100, 0.1f);
        assertThat(boundaries).isEmpty();
    }

    @Test
    void sentenceEndsAfterSevenHundredMillisecondsOfSilence() {
        feed(10, 0.1f);
        feed(30, 0.9f);
        feed(21, 0.1f);
        assertThat(boundaries).containsExactly(Event.START);
        feed(1, 0.1f);
        assertThat(boundaries).containsExactly(Event.START, Event.END);
        assertThat(segmenter.start()).isEqualTo(10 * 512);
        assertThat(segmenter.lastSpeechEnd()).isEqualTo(40 * 512);
    }

    @Test
    void shortPauseDoesNotSplitASentence() {
        feed(20, 0.9f);
        feed(10, 0.1f);
        feed(20, 0.9f);
        assertThat(boundaries).containsExactly(Event.START);
    }

    @Test
    void longPauseSeparatesTwoSentences() {
        feed(20, 0.9f);
        feed(25, 0.1f);
        feed(20, 0.9f);
        feed(25, 0.1f);
        assertThat(boundaries).containsExactly(Event.START, Event.END, Event.START, Event.END);
    }

    @Test
    void endlessSpeechIsSplitAtFifteenSeconds() {
        feed(16_000 * 16 / 512, 0.9f);
        assertThat(boundaries).containsExactly(Event.START, Event.END, Event.START);
    }

    private void feed(int windows, float probability) {
        for (int i = 0; i < windows; i++, position += 512) {
            Event event = segmenter.accept(position, probability);
            if (event == Event.START || event == Event.END) {
                boundaries.add(event);
            }
        }
    }
}
