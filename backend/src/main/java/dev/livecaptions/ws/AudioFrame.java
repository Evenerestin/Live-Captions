package dev.livecaptions.ws;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Binary message: int64 position of the first sample, then 16-bit mono PCM. All little-endian. */
public record AudioFrame(long firstSample, float[] samples) {
    static final int HEADER_BYTES = Long.BYTES;
    /** One second of audio. Clients send about 100 ms. */
    static final int MAX_BYTES = HEADER_BYTES + 16_000 * Short.BYTES;

    public static AudioFrame parse(ByteBuffer message) {
        int size = message.remaining();
        if (size <= HEADER_BYTES || (size - HEADER_BYTES) % Short.BYTES != 0) {
            throw new ProtocolException("bad_frame", "Audio frame has an invalid length: " + size);
        }
        if (size > MAX_BYTES) {
            throw new ProtocolException("bad_frame", "Audio frame is longer than one second");
        }
        ByteBuffer buffer = message.slice().order(ByteOrder.LITTLE_ENDIAN);
        long firstSample = buffer.getLong();
        if (firstSample < 0) {
            throw new ProtocolException("bad_frame", "Sample position is negative");
        }
        float[] samples = new float[buffer.remaining() / Short.BYTES];
        for (int i = 0; i < samples.length; i++) {
            samples[i] = buffer.getShort() / 32768f;
        }
        return new AudioFrame(firstSample, samples);
    }
}
