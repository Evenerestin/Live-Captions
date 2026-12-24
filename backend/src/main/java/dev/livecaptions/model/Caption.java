package dev.livecaptions.model;

/**
 * One revision of one utterance. A revision carries the full text, never a diff.
 *
 * @param id    utterance number, increasing within a session, with sounds numbered separately; a translation keeps the id of its source
 * @param kind  recognized speech, its English caption, or a sound such as "[applause]"; viewers see the last two
 * @param start milliseconds from sample 0
 * @param end   milliseconds from sample 0
 * @param isFinal no further revision of this id and kind follows
 */
public record Caption(long id, Kind kind, long start, long end, String text, boolean isFinal) {
    public enum Kind { SOURCE, ENGLISH, SOUND }
}
