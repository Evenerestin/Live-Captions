package dev.livecaptions.translate;

public interface Translator {
    /**
     * Translates one sentence into English. Blocks until done.
     *
     * @return the translation, or an empty string when there is nothing to show
     * @throws RuntimeException when the translation fails or times out
     */
    String toEnglish(String text);
}
