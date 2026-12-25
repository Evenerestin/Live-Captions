package dev.livecaptions.translate;

import java.util.List;

public interface Translator {
    /**
     * Translates one sentence into English. Blocks until done.
     *
     * @return the translation, or an empty string when there is nothing to show
     * @throws RuntimeException when the translation fails or times out
     */
    String toEnglish(String text);

    /** @param notes what the speaker wrote about the names and terms in this sentence; may be empty */
    default String toEnglish(String text, List<String> notes) {
        return toEnglish(text);
    }
}
