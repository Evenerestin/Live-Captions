package dev.livecaptions.asr;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.OnlineModelConfig;
import com.k2fsa.sherpa.onnx.OnlineRecognizer;
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OnlineStream;
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig;
import dev.livecaptions.pipeline.AudioClock;
import java.nio.file.Files;
import java.nio.file.Path;

/** Multilingual cache-aware streaming model: each chunk is decoded once, so partial results are free. */
public final class NemotronRecognizer implements SpeechRecognizer, AutoCloseable {
    /** Enough silence to push the last word through the model's 560 ms chunk. */
    private static final int TAIL_PADDING = AudioClock.samples(800);

    private final OnlineRecognizer recognizer;

    public NemotronRecognizer(Path modelDir, int threads) {
        for (String file : new String[] {"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"}) {
            // The native library aborts the whole JVM on a missing file, so check first.
            if (!Files.isRegularFile(modelDir.resolve(file))) {
                throw new IllegalStateException(
                        "Speech model file missing: " + modelDir.resolve(file).toAbsolutePath() + ". Run scripts/setup.ps1.");
            }
        }
        var transducer = OnlineTransducerModelConfig.builder()
                .setEncoder(modelDir.resolve("encoder.int8.onnx").toString())
                .setDecoder(modelDir.resolve("decoder.int8.onnx").toString())
                .setJoiner(modelDir.resolve("joiner.int8.onnx").toString())
                .build();
        var model = OnlineModelConfig.builder()
                .setTransducer(transducer)
                .setTokens(modelDir.resolve("tokens.txt").toString())
                .setNumThreads(threads)
                .setDebug(false)
                .build();
        recognizer = new OnlineRecognizer(OnlineRecognizerConfig.builder()
                .setFeatureConfig(FeatureConfig.builder()
                        .setSampleRate(AudioClock.SAMPLE_RATE)
                        .setFeatureDim(128)
                        .build())
                .setOnlineModelConfig(model)
                .setDecodingMethod("greedy_search")
                .build());
    }

    @Override
    public Utterance begin(String language) {
        OnlineStream stream = recognizer.createStream();
        if (!"auto".equals(language)) {
            stream.setOption("language", language);
        }
        return new StreamUtterance(stream);
    }

    @Override
    public void close() {
        recognizer.release();
    }

    private final class StreamUtterance implements Utterance {
        private final OnlineStream stream;

        private StreamUtterance(OnlineStream stream) {
            this.stream = stream;
        }

        @Override
        public String accept(float[] samples) {
            stream.acceptWaveform(samples, AudioClock.SAMPLE_RATE);
            return decode();
        }

        @Override
        public String finish() {
            stream.acceptWaveform(new float[TAIL_PADDING], AudioClock.SAMPLE_RATE);
            stream.inputFinished();
            return decode();
        }

        private String decode() {
            while (recognizer.isReady(stream)) {
                recognizer.decode(stream);
            }
            return recognizer.getResult(stream).getText().strip();
        }

        @Override
        public void close() {
            stream.release();
        }
    }
}
