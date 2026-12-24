package dev.livecaptions.sound;

import com.k2fsa.sherpa.onnx.AudioEvent;
import com.k2fsa.sherpa.onnx.AudioTagging;
import com.k2fsa.sherpa.onnx.AudioTaggingConfig;
import com.k2fsa.sherpa.onnx.AudioTaggingModelConfig;
import com.k2fsa.sherpa.onnx.OfflineStream;
import dev.livecaptions.pipeline.AudioClock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** CED-mini, a small AudioSet tagger: about 11 ms of one CPU core per two-second window. */
public final class CedClassifier implements SoundClassifier, AutoCloseable {
    private static final int TOP_CLASSES = 20;

    private final AudioTagging tagger;

    public CedClassifier(Path modelDir) {
        Path model = modelDir.resolve("model.int8.onnx");
        Path labels = modelDir.resolve("class_labels_indices.csv");
        for (Path file : new Path[] {model, labels}) {
            // The native library aborts the whole JVM on a missing file, so check first.
            if (!Files.isRegularFile(file)) {
                throw new IllegalStateException(
                        "Sound model file missing: " + file.toAbsolutePath() + ". Run scripts/setup.ps1.");
            }
        }
        tagger = new AudioTagging(AudioTaggingConfig.builder()
                .setModel(AudioTaggingModelConfig.builder()
                        .setCED(model.toString())
                        .setNumThreads(1)
                        .setDebug(false)
                        .build())
                .setLabels(labels.toString())
                .setTopK(TOP_CLASSES)
                .build());
    }

    @Override
    public Map<String, Float> classify(float[] samples) {
        OfflineStream stream = tagger.createStream();
        try {
            stream.acceptWaveform(samples, AudioClock.SAMPLE_RATE);
            var scores = new HashMap<String, Float>();
            for (AudioEvent event : tagger.compute(stream, TOP_CLASSES)) {
                scores.put(event.getName(), event.getProb());
            }
            return scores;
        } finally {
            stream.release();
        }
    }

    @Override
    public void close() {
        tagger.release();
    }
}
