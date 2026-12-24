package dev.livecaptions.asr;

/** Scores one window of audio. Stateful: windows must arrive in order. */
public interface VoiceActivity extends AutoCloseable {
    int WINDOW = 512;

    /** Probability from 0 to 1 that the window contains speech. */
    float probability(float[] window);

    void reset();

    @Override
    void close();
}
