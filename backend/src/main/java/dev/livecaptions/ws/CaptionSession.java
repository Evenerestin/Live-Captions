package dev.livecaptions.ws;

import dev.livecaptions.model.Caption;
import dev.livecaptions.pipeline.EnglishStage;
import dev.livecaptions.pipeline.SpeechPipeline;
import dev.livecaptions.sound.SoundPipeline;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * One sender. Network threads only enqueue audio; a dedicated platform thread runs the CPU-bound
 * recognition, so a slow model never blocks the socket.
 */
final class CaptionSession {
    private static final Logger log = LoggerFactory.getLogger(CaptionSession.class);
    private static final Duration DRAIN_TIMEOUT = Duration.ofSeconds(10);

    private final BlockingQueue<AudioFrame> queue;
    private final SpeechPipeline pipeline;
    private final EnglishStage english;
    private final SoundPipeline sounds;
    private final Runnable onFinished;
    private final Thread worker;
    private volatile boolean stopping;
    private volatile boolean aborted;
    private long dropped;

    /** @param onFinished runs on the worker thread after every resource is released */
    CaptionSession(
            String id,
            int queueFrames,
            SpeechPipeline pipeline,
            EnglishStage english,
            SoundPipeline sounds,
            Runnable onFinished) {
        this.queue = new ArrayBlockingQueue<>(queueFrames);
        this.pipeline = pipeline;
        this.english = english;
        this.sounds = sounds;
        this.onFinished = onFinished;
        this.worker = Thread.ofPlatform().name("asr-" + id).start(this::run);
    }

    void accept(AudioFrame frame) {
        // A dropped frame shows up as a gap in sample positions, so caption times stay correct.
        if (!queue.offer(frame) && dropped++ % 10 == 0) {
            log.warn("Recognition is falling behind, {} audio frames dropped", dropped);
        }
    }

    /** Processes what is queued, then finishes. */
    void stop() {
        stopping = true;
    }

    /** Finishes as soon as possible and discards queued audio. */
    void abort() {
        aborted = true;
    }

    private void run() {
        try (pipeline; english) {
            while (!aborted) {
                AudioFrame frame = queue.poll(100, TimeUnit.MILLISECONDS);
                if (frame != null) {
                    pipeline.accept(frame.firstSample(), frame.samples());
                    sounds.accept(frame.firstSample(), frame.samples());
                } else if (stopping) {
                    pipeline.finish();
                    english.drain(DRAIN_TIMEOUT);
                    break;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            log.error("Caption session failed", e);
        } finally {
            onFinished.run();
        }
    }

    /** Logs timing only; the spoken text is logged at DEBUG. */
    static void logCaption(Caption caption) {
        if (caption.isFinal()) {
            log.info("{} caption {} final, {}-{} ms", caption.kind(), caption.id(), caption.start(), caption.end());
        }
        log.debug("{} {}: {}", caption.kind(), caption.id(), caption.text());
    }
}
