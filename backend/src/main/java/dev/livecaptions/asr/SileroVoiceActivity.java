package dev.livecaptions.asr;

import com.k2fsa.sherpa.onnx.SileroVadModelConfig;
import com.k2fsa.sherpa.onnx.Vad;
import com.k2fsa.sherpa.onnx.VadModelConfig;
import dev.livecaptions.pipeline.AudioClock;

public final class SileroVoiceActivity implements VoiceActivity {
    private final Vad vad;

    public SileroVoiceActivity(String model) {
        var silero = SileroVadModelConfig.builder().setModel(model).setWindowSize(WINDOW).build();
        vad = new Vad(VadModelConfig.builder()
                .setSileroVadModelConfig(silero)
                .setSampleRate(AudioClock.SAMPLE_RATE)
                .setNumThreads(1)
                .setProvider("cpu")
                .setDebug(false)
                .build());
    }

    @Override
    public float probability(float[] window) {
        return vad.compute(window);
    }

    @Override
    public void reset() {
        vad.reset();
    }

    @Override
    public void close() {
        vad.release();
    }
}
