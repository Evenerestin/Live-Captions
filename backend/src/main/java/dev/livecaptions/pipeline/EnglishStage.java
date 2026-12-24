package dev.livecaptions.pipeline;

import dev.livecaptions.model.Caption;
import dev.livecaptions.translate.EnglishDetector;
import dev.livecaptions.translate.Translator;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Turns source captions into English ones, in id order. English speech passes straight through,
 * partial revisions included; everything else is translated once final, off the recognition thread.
 */
public final class EnglishStage implements AutoCloseable {
    private static final Logger log = LoggerFactory.getLogger(EnglishStage.class);

    private final Translator translator;
    private final Consumer<Caption> output;
    private final ThreadPoolExecutor worker;
    private final AtomicInteger pending = new AtomicInteger();

    public EnglishStage(Translator translator, int queueSentences, Consumer<Caption> output) {
        this.translator = translator;
        this.output = output;
        this.worker = new ThreadPoolExecutor(
                1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(queueSentences),
                Thread.ofVirtual().name("translate-", 0).factory());
    }

    /** Called from the recognition thread only. Never blocks. */
    public void accept(Caption source) {
        boolean english = EnglishDetector.isEnglish(source.text());
        // Jumping ahead of a sentence still being translated would put captions out of order.
        if (english && pending.get() == 0) {
            output.accept(inEnglish(source, source.text()));
            return;
        }
        if (!source.isFinal()) {
            return;
        }
        pending.incrementAndGet();
        try {
            worker.execute(() -> {
                try {
                    String text = english ? source.text() : translate(source);
                    if (!text.isEmpty()) {
                        output.accept(inEnglish(source, text));
                    }
                } finally {
                    pending.decrementAndGet();
                }
            });
        } catch (RejectedExecutionException e) {
            pending.decrementAndGet();
            log.warn("Translation queue is full, caption {} stays untranslated", source.id());
        }
    }

    private String translate(Caption source) {
        long started = System.nanoTime();
        try {
            String text = translator.toEnglish(source.text());
            log.info("Translated caption {} in {} ms", source.id(), (System.nanoTime() - started) / 1_000_000);
            return text;
        } catch (RuntimeException e) {
            log.warn("Translation of caption {} failed after {} ms: {}",
                    source.id(), (System.nanoTime() - started) / 1_000_000, e.toString());
            return "";
        }
    }

    /** Waits for queued sentences to finish. */
    public void drain(Duration timeout) {
        worker.shutdown();
        try {
            if (!worker.awaitTermination(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                log.warn("Gave up on {} pending translations", pending.get());
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        worker.shutdownNow();
    }

    private static Caption inEnglish(Caption source, String text) {
        return new Caption(source.id(), Caption.Kind.ENGLISH, source.start(), source.end(), text, source.isFinal());
    }
}
