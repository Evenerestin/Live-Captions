package dev.livecaptions.ws;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

class ProtocolTest {
    private final JsonMapper mapper = JsonMapper.shared();

    @Test
    void parsesAnAudioFrame() {
        ByteBuffer message = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN);
        message.putLong(48_000).putShort((short) 16384).putShort((short) -32768).flip();

        AudioFrame frame = AudioFrame.parse(message);

        assertThat(frame.firstSample()).isEqualTo(48_000);
        assertThat(frame.samples()).containsExactly(0.5f, -1f);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 4, 8, 9, 11, AudioFrame.MAX_BYTES + 2})
    void rejectsFramesOfInvalidLength(int size) {
        assertThatThrownBy(() -> AudioFrame.parse(ByteBuffer.allocate(size))).isInstanceOf(ProtocolException.class);
    }

    @Test
    void parsesControlMessages() {
        assertThat(ClientMessage.parse("{\"type\":\"start\",\"sampleRate\":16000,\"channels\":1,\"language\":\"pl\"}", mapper))
                .isEqualTo(new ClientMessage.Start("pl", ""));
        assertThat(ClientMessage.parse("{\"type\":\"start\",\"sampleRate\":16000,\"channels\":1,\"notes\":\"MoQ: a protocol\"}", mapper))
                .isEqualTo(new ClientMessage.Start("auto", "MoQ: a protocol"));
        assertThat(ClientMessage.parse("{\"type\":\"stop\"}", mapper)).isEqualTo(new ClientMessage.Stop());
    }

    @Test
    void rejectsNotesThatAreTooLong() {
        String json = "{\"type\":\"start\",\"sampleRate\":16000,\"channels\":1,\"notes\":\""
                + "x".repeat(ClientMessage.MAX_NOTES + 1) + "\"}";
        assertThatThrownBy(() -> ClientMessage.parse(json, mapper)).isInstanceOf(ProtocolException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "", "not json", "[]", "{\"type\":\"unknown\"}",
        "{\"type\":\"start\",\"sampleRate\":48000,\"channels\":1}",
        "{\"type\":\"start\",\"sampleRate\":16000,\"channels\":1,\"language\":\"../etc\"}"
    })
    void rejectsInvalidControlMessages(String json) {
        assertThatThrownBy(() -> ClientMessage.parse(json, mapper)).isInstanceOf(ProtocolException.class);
    }
}
