package dev.livecaptions.ws;

import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Text messages a client may send. */
public sealed interface ClientMessage {
    int MAX_NOTES = 20_000;

    /**
     * @param language primary language tag such as "pl", or "auto"
     * @param notes the speaker's own notes with names and terms, or an empty string
     */
    record Start(String language, String notes) implements ClientMessage {}

    record Stop() implements ClientMessage {}

    Pattern LANGUAGE = Pattern.compile("auto|[a-z]{2,3}");

    static ClientMessage parse(String json, JsonMapper mapper) {
        JsonNode node;
        try {
            node = mapper.readTree(json);
        } catch (JacksonException e) {
            throw new ProtocolException("bad_message", "Message is not valid JSON");
        }
        return switch (node.path("type").asString("")) {
            case "start" -> {
                if (node.path("sampleRate").asInt(0) != 16_000 || node.path("channels").asInt(0) != 1) {
                    throw new ProtocolException("bad_format", "Audio must be 16 kHz mono");
                }
                String language = node.path("language").asString("auto");
                if (!LANGUAGE.matcher(language).matches()) {
                    throw new ProtocolException("bad_language", "Language must be \"auto\" or a tag such as \"pl\"");
                }
                String notes = node.path("notes").asString("");
                if (notes.length() > MAX_NOTES) {
                    throw new ProtocolException("bad_notes", "Notes are limited to " + MAX_NOTES + " characters");
                }
                yield new Start(language, notes);
            }
            case "stop" -> new Stop();
            default -> throw new ProtocolException("bad_message", "Unknown message type");
        };
    }
}
