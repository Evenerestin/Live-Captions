package dev.livecaptions.translate;

import java.util.Locale;
import java.util.Set;

/**
 * Decides whether text can skip translation. Strict on purpose: English mistaken for a foreign
 * language only costs a needless translation, while the opposite would show untranslated text.
 */
public final class EnglishDetector {
    private static final int MIN_WORDS = 3;
    private static final double MIN_RATIO = 0.25;

    /** Frequent English words. Some exist elsewhere too, which is what {@link #FOREIGN} is for. */
    private static final Set<String> COMMON = Set.of(
            "the", "and", "of", "is", "are", "was", "were", "be", "been", "it", "it's", "this", "that", "these",
            "those", "you", "your", "we", "our", "they", "their", "he", "she", "his", "her", "my", "with", "for",
            "from", "have", "has", "had", "not", "don't", "can", "could", "will", "would", "should", "what", "when",
            "where", "which", "who", "how", "why", "there", "here", "about", "because", "but", "if", "then", "than",
            "i'm", "i've", "we're", "you're", "let's", "that's", "going", "just", "like", "now", "today", "hello",
            "some", "all", "by", "an", "at", "as", "or", "so", "into", "out", "up", "down", "over", "new", "very",
            "do", "does", "did", "i", "its", "them", "one", "more", "also", "first", "show", "thank", "thanks",
            "to", "in", "on", "a", "however", "me", "us", "no", "yes", "after", "before");

    /** Frequent words of other languages that English never uses. A single one rules English out. */
    private static final Set<String> FOREIGN = Set.of(
            "jest", "nie", "si", "czy", "ale", "jak", "dla", "tak", "ja", "der", "das", "und", "ist", "nicht",
            "ich", "wir", "ein", "eine", "mit", "de", "het", "een", "en", "niet", "van", "ik", "le", "la", "les",
            "des", "est", "et", "que", "vous", "je", "pas", "el", "los", "las", "es", "por", "una", "un", "il",
            "che", "di", "non", "sono", "per", "um", "uma", "nao", "com", "eu", "och", "det", "jag", "som", "ve",
            "bir", "bu", "ze", "na");

    private EnglishDetector() {}

    public static boolean isEnglish(String text) {
        if (text.chars().anyMatch(c -> Character.isLetter(c) && c > 0x7F)) {
            return false;
        }
        String[] words = text.toLowerCase(Locale.ROOT).replace('\u2019', '\'').split("[^a-z']+");
        int total = 0;
        int common = 0;
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (FOREIGN.contains(word)) {
                return false;
            }
            total++;
            if (COMMON.contains(word)) {
                common++;
            }
        }
        return total >= MIN_WORDS && common >= 2 && (double) common / total >= MIN_RATIO;
    }
}
