package dev.livecaptions.pipeline;

import dev.livecaptions.asr.SpeechRecognizer;
import dev.livecaptions.asr.VadSegmenter;
import dev.livecaptions.asr.VoiceActivity;
import dev.livecaptions.model.Caption;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Audio in, source-language captions out. Single-threaded; owned by one session. */
public final class SpeechPipeline implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(SpeechPipeline.class);

    /** Audio kept from before speech is detected, so the first syllable is not cut off. */
    private static final int PRE_ROLL_WINDOWS = 10;
    /** Shorter gaps are padded with silence; longer ones end the utterance. */
    private static final int MAX_PADDED_GAP = AudioClock.samples(300);

    private final VoiceActivity vad;
    private final SpeechRecognizer recognizer;
    private final Consumer<Caption> output;
    private final String language;
    private final VadSegmenter segmenter = new VadSegmenter();
    private final ArrayDeque<float[]> preRoll = new ArrayDeque<>();

    private final float[] window = new float[VoiceActivity.WINDOW];
    private int filled;
    private long nextSample;

    private long nextId;
    private SpeechRecognizer.Utterance utterance;
    private String lastText = "";

    public SpeechPipeline(VoiceActivity vad, SpeechRecognizer recognizer, String language, Consumer<Caption> output) {
        this.vad = vad;
        this.recognizer = recognizer;
        this.language = language;
        this.output = output;
    }

    /** @param firstSample position of {@code samples[0]} since the start of the session */
    public void accept(long firstSample, float[] samples) {
        long gap = firstSample - nextSample;
        if (gap < 0) {
            log.warn("Ignoring audio frame at sample {}: expected {} or later", firstSample, nextSample);
            return;
        }
        if (gap > 0) {
            log.warn("Audio gap of {} ms at sample {}", AudioClock.toMillis(gap), nextSample);
            if (gap <= MAX_PADDED_GAP) {
                append(new float[(int) gap]);
            } else {
                finishUtterance();
                segmenter.reset();
                vad.reset();
                preRoll.clear();
                filled = 0;
                nextSample = firstSample;
            }
        }
        append(samples);
    }

    /** Completes the utterance in progress, if any. */
    public void finish() {
        finishUtterance();
        segmenter.reset();
    }

    private void append(float[] samples) {
        int offset = 0;
        while (offset < samples.length) {
            int count = Math.min(window.length - filled, samples.length - offset);
            System.arraycopy(samples, offset, window, filled, count);
            filled += count;
            offset += count;
            nextSample += count;
            if (filled == window.length) {
                filled = 0;
                processWindow(nextSample - window.length, window.clone());
            }
        }
    }

    private void processWindow(long start, float[] samples) {
        switch (segmenter.accept(start, vad.probability(samples))) {
            case SILENCE -> {
                preRoll.addLast(samples);
                if (preRoll.size() > PRE_ROLL_WINDOWS) {
                    preRoll.removeFirst();
                }
            }
            case START -> {
                utterance = recognizer.begin(language);
                lastText = "";
                preRoll.forEach(utterance::accept);
                preRoll.clear();
                recognize(samples);
            }
            case SPEECH -> recognize(samples);
            case END -> {
                recognize(samples);
                finishUtterance();
                // Silero's state drifts on long streams until quiet speech scores as silence.
                vad.reset();
            }
        }
    }

    private void recognize(float[] samples) {
        String text = utterance.accept(samples);
        if (!text.isEmpty() && !text.equals(lastText)) {
            lastText = text;
            emit(text, false);
        }
    }

    private void finishUtterance() {
        if (utterance == null) {
            return;
        }
        try (var finished = utterance) {
            String text = finished.finish();
            if (!text.isEmpty()) {
                emit(text, true);
                nextId++;
            }
        } finally {
            utterance = null;
        }
    }

    private void emit(String text, boolean isFinal) {
        output.accept(new Caption(
                nextId,
                Caption.Kind.SOURCE,
                AudioClock.toMillis(segmenter.start()),
                AudioClock.toMillis(segmenter.lastSpeechEnd()),
                text,
                isFinal));
    }

    @Override
    public void close() {
        if (utterance != null) {
            utterance.close();
            utterance = null;
        }
        vad.close();
    }
}
