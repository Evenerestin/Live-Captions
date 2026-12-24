package dev.livecaptions.asr;

/** A streaming speech-to-text model shared by all sessions. */
public interface SpeechRecognizer {
    /** @param language BCP 47 primary tag such as "pl", or "auto" to let the model detect it */
    Utterance begin(String language);

    /** Decoding state for one utterance. Used by a single thread. */
    interface Utterance extends AutoCloseable {
        /** Feeds audio and returns everything recognized so far. */
        String accept(float[] samples);

        /** Flushes buffered audio and returns the final text. */
        String finish();

        @Override
        void close();
    }
}
