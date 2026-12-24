package dev.livecaptions.sound;

import java.util.Set;

/**
 * Sounds worth captioning, each covering the model classes that people would call the same thing.
 *
 * <p>Left out on purpose: typing and mouse clicks, which would never stop on many streams, and
 * classes the model often confuses, such as breaking glass.
 */
public enum Sound {
    APPLAUSE("applause", 0.5, 1, "Applause", "Clapping"),
    LAUGHTER("laughter", 0.5, 1,
            "Laughter", "Baby laughter", "Giggle", "Snicker", "Belly laugh", "Chuckle, chortle"),
    /** Many short noises briefly look like music, so it has to last. */
    MUSIC("music", 0.5, 3, "Music"),
    COUGH("cough", 0.5, 1, "Cough"),
    KNOCK("knocking", 0.4, 1, "Knock"),
    DOG("dog barking", 0.5, 1, "Dog", "Bark", "Bow-wow"),
    BABY("baby crying", 0.5, 1, "Baby cry, infant cry", "Crying, sobbing"),
    SIREN("siren", 0.5, 1, "Siren", "Civil defense siren"),
    ALARM("alarm", 0.5, 1, "Smoke detector, smoke alarm", "Fire alarm");

    private final String label;
    private final double threshold;
    private final int windows;
    private final Set<String> classes;

    Sound(String label, double threshold, int windows, String... classes) {
        this.label = label;
        this.threshold = threshold;
        this.windows = windows;
        this.classes = Set.of(classes);
    }

    /** What viewers read, in the bracketed style of subtitles for the deaf and hard of hearing. */
    public String caption() {
        return "[" + label + "]";
    }

    public double threshold() {
        return threshold;
    }

    /** Consecutive windows that must reach the threshold. */
    public int windows() {
        return windows;
    }

    /** AudioSet class names that count as this sound. */
    public Set<String> classes() {
        return classes;
    }
}
