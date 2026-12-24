package dev.livecaptions.sound;

import dev.livecaptions.model.Caption;
import dev.livecaptions.pipeline.AudioClock;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Audio in, captions such as "[applause]" out. Runs next to speech recognition on the same audio,
 * so a sound is noticed while someone talks. Single-threaded; owned by one session.
 */
public final class SoundPipeline {
    private static final Logger log = LoggerFactory.getLogger(SoundPipeline.class);

    static final int WINDOW = AudioClock.samples(2000);
    static final int HOP = AudioClock.samples(500);

    /** Quieter windows are skipped: the model finds patterns in near-silence. */
    private static final double MIN_RMS = 0.002;
    /** A sound is new again after this long without it. */
    private static final int FORGET_AFTER = AudioClock.samples(3000);
    /** A sound that goes on is repeated this often, for viewers who joined or looked away. */
    private static final int REPEAT_AFTER = AudioClock.samples(30_000);
    /** A sound is usually recognized once it fills about this much of the window. */
    private static final int ONSET = AudioClock.samples(1000);

    private final SoundClassifier classifier;
    private final Consumer<Caption> output;
    private final float[] recent = new float[WINDOW];
    private final Map<Sound, State> states = new EnumMap<>(Sound.class);

    private long nextSample;
    private int filled;
    private int sinceLastCheck;
    private long nextId;
    private long lastStart = -1;

    private static final class State {
        int streak;
        long lastHeard;
        long lastCaptioned;
        boolean active;
    }

    public SoundPipeline(SoundClassifier classifier, Consumer<Caption> output) {
        this.classifier = classifier;
        this.output = output;
    }

    /** @param firstSample position of {@code samples[0]} since the start of the session */
    public void accept(long firstSample, float[] samples) {
        if (firstSample < nextSample) {
            return;
        }
        if (firstSample > nextSample) {
            // Sound from before and after a gap must not be judged as one stretch.
            filled = 0;
            sinceLastCheck = 0;
            nextSample = firstSample;
        }
        int offset = 0;
        while (offset < samples.length) {
            int count = Math.min(HOP - sinceLastCheck, samples.length - offset);
            append(samples, offset, count);
            offset += count;
            sinceLastCheck += count;
            nextSample += count;
            if (sinceLastCheck == HOP) {
                sinceLastCheck = 0;
                if (filled == WINDOW) {
                    check();
                }
            }
        }
    }

    private void append(float[] samples, int offset, int count) {
        System.arraycopy(recent, count, recent, 0, WINDOW - count);
        System.arraycopy(samples, offset, recent, WINDOW - count, count);
        filled = Math.min(WINDOW, filled + count);
    }

    private void check() {
        double loudness = rms(recent);
        Map<String, Float> scores = loudness < MIN_RMS ? Map.of() : classifier.classify(recent.clone());
        if (log.isDebugEnabled() && !scores.isEmpty()) {
            log.debug("At {} ms, loudness {}: {}", AudioClock.toMillis(nextSample), format(loudness), describe(scores));
        }
        for (Sound sound : Sound.values()) {
            State state = states.computeIfAbsent(sound, s -> new State());
            if (score(sound, scores) < sound.threshold()) {
                state.streak = 0;
                if (nextSample - state.lastHeard >= FORGET_AFTER) {
                    state.active = false;
                }
                continue;
            }
            state.lastHeard = nextSample;
            boolean due = !state.active || nextSample - state.lastCaptioned >= REPEAT_AFTER;
            if (++state.streak >= sound.windows() && due) {
                state.active = true;
                state.lastCaptioned = nextSample;
                emit(sound);
            }
        }
    }

    /** Chance that at least one of the sound's classes is present, treating them as independent. */
    private static double score(Sound sound, Map<String, Float> scores) {
        double absent = 1;
        for (String name : sound.classes()) {
            absent *= 1 - scores.getOrDefault(name, 0f);
        }
        return 1 - absent;
    }

    private void emit(Sound sound) {
        long end = AudioClock.toMillis(nextSample);
        // Viewers receive sounds as a track whose entries must start in increasing order.
        long start = Math.max(lastStart + 1, AudioClock.toMillis(nextSample - ONSET - (sound.windows() - 1L) * HOP));
        lastStart = start;
        output.accept(new Caption(nextId++, Caption.Kind.SOUND, start, end, sound.caption(), true));
    }

    private static String describe(Map<String, Float> scores) {
        return scores.entrySet().stream()
                .sorted(Map.Entry.<String, Float>comparingByValue().reversed())
                .limit(5)
                .map(entry -> entry.getKey() + " " + format(entry.getValue()))
                .collect(Collectors.joining(", "));
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.3f", value);
    }

    private static double rms(float[] samples) {
        double sum = 0;
        for (float sample : samples) {
            sum += sample * sample;
        }
        return Math.sqrt(sum / samples.length);
    }
}
