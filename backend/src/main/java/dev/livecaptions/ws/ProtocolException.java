package dev.livecaptions.ws;

/** The client broke the protocol. Reported to it, then the connection is closed. */
public class ProtocolException extends RuntimeException {
    private final String code;

    public ProtocolException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
