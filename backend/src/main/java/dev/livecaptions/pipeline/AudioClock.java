package dev.livecaptions.pipeline;

/** Converts sample positions to caption time. The system clock is never involved. */
public final class AudioClock {
    public static final int SAMPLE_RATE = 16_000;

    private AudioClock() {}

    public static long toMillis(long sample) {
        return sample * 1000 / SAMPLE_RATE;
    }

    public static int samples(int millis) {
        return millis * SAMPLE_RATE / 1000;
    }
}
