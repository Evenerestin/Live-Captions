package dev.livecaptions.asr;

import static dev.livecaptions.pipeline.AudioClock.samples;

/**
 * Turns per-window speech probabilities into utterance boundaries. Pure state machine: no model, no
 * audio, no clock.
 */
public final class VadSegmenter {
    public enum Event { SILENCE, START, SPEECH, END }

    static final float START_THRESHOLD = 0.5f;
    /** Lower than the start threshold, so quiet syllables do not split a sentence. */
    static final float KEEP_THRESHOLD = 0.35f;
    static final int END_SILENCE = samples(700);
    static final int MAX_LENGTH = samples(15_000);

    private boolean active;
    private long start;
    private long lastSpeechEnd;

    /** @param windowStart position of the window's first sample */
    public Event accept(long windowStart, float probability) {
        long windowEnd = windowStart + VoiceActivity.WINDOW;
        if (!active) {
            if (probability < START_THRESHOLD) {
                return Event.SILENCE;
            }
            active = true;
            start = windowStart;
            lastSpeechEnd = windowEnd;
            return Event.START;
        }
        if (probability >= KEEP_THRESHOLD) {
            lastSpeechEnd = windowEnd;
        }
        boolean silent = windowEnd - lastSpeechEnd >= END_SILENCE;
        boolean tooLong = windowEnd - start >= MAX_LENGTH;
        if (silent || tooLong) {
            active = false;
            return Event.END;
        }
        return Event.SPEECH;
    }

    public void reset() {
        active = false;
    }

    public boolean active() {
        return active;
    }

    public long start() {
        return start;
    }

    /** End of the last window that contained speech, excluding the trailing silence. */
    public long lastSpeechEnd() {
        return lastSpeechEnd;
    }
}
