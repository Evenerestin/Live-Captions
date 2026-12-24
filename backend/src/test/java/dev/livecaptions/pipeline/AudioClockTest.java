package dev.livecaptions.pipeline;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class AudioClockTest {
    @Test
    void convertsSamplesToMilliseconds() {
        assertThat(AudioClock.toMillis(0)).isZero();
        assertThat(AudioClock.toMillis(16_000)).isEqualTo(1000);
        assertThat(AudioClock.toMillis(8)).isZero();
        assertThat(AudioClock.toMillis(16_000L * 3600 * 48)).isEqualTo(3600L * 48 * 1000);
    }
}
