package dev.livecaptions.translate;

/** Used when translation is switched off: only speech that is already English is captioned. */
public final class DisabledTranslator implements Translator {
    @Override
    public String toEnglish(String text) {
        return "";
    }
}
