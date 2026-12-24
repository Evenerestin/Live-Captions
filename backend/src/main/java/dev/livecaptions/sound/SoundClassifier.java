package dev.livecaptions.sound;

import java.util.Map;

/** Scores a stretch of audio against AudioSet classes. Implementations are thread-safe. */
public interface SoundClassifier {
    /** @return the likeliest class names with probabilities; classes left out are unlikely */
    Map<String, Float> classify(float[] samples);
}
