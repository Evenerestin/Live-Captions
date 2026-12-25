package dev.livecaptions.notes;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * One piece of the speaker's notes, small enough to put in a prompt.
 *
 * @param terms names and terms it contains, which speech recognition is likely to misspell
 */
record Passage(String text, List<Term> terms) {
    static final int MAX_LENGTH = 300;
    static final int MAX_PASSAGES = 200;
    private static final int MIN_KEY = 3;

    /** @param words how many words it is written with */
    record Term(String key, int words) {}

    private static final Pattern BULLET = Pattern.compile("^[\\s>#*•-]+");
    private static final Pattern SENTENCE_END = Pattern.compile("(?<=[.!?。])\\s+");
    /** "Term: explanation" or "Term - explanation". */
    private static final Pattern DEFINITION = Pattern.compile("^(.{2,40}?)(?::| [-–—])\\s");
    private static final Pattern CAPITALIZED = Pattern.compile("\\p{Lu}[\\p{L}\\p{N}.-]*(?: \\p{Lu}[\\p{L}\\p{N}.-]*){0,3}");

    /** Every line is a passage. Long lines are cut between sentences. */
    static List<Passage> split(String notes) {
        var passages = new ArrayList<Passage>();
        for (String line : notes.split("\\R")) {
            var passage = new StringBuilder();
            for (String sentence : SENTENCE_END.split(BULLET.matcher(line).replaceFirst("").strip())) {
                if (!passage.isEmpty() && passage.length() + sentence.length() >= MAX_LENGTH) {
                    add(passages, passage.toString());
                    passage.setLength(0);
                }
                passage.append(passage.isEmpty() ? "" : " ").append(sentence);
            }
            add(passages, passage.toString());
        }
        return List.copyOf(passages);
    }

    private static void add(List<Passage> passages, String text) {
        for (int at = 0; at < text.length() && passages.size() < MAX_PASSAGES; at += MAX_LENGTH) {
            String part = text.substring(at, Math.min(text.length(), at + MAX_LENGTH));
            passages.add(new Passage(part, terms(part)));
        }
    }

    private static List<Term> terms(String text) {
        Set<Term> terms = new LinkedHashSet<>();
        Matcher definition = DEFINITION.matcher(text);
        if (definition.find()) {
            addTerm(terms, definition.group(1));
        }
        Matcher name = CAPITALIZED.matcher(text);
        while (name.find()) {
            String found = name.group();
            // A single capitalized word at the start is usually just the start of a sentence.
            boolean ordinary = name.start() == 0 && found.substring(1).equals(found.substring(1).toLowerCase());
            if (!ordinary) {
                addTerm(terms, found);
            }
        }
        return List.copyOf(terms);
    }

    private static void addTerm(Set<Term> terms, String text) {
        String key = SoundKey.of(text);
        if (key.length() >= MIN_KEY) {
            terms.add(new Term(key, text.strip().split("[\\s-]+").length));
        }
    }
}
