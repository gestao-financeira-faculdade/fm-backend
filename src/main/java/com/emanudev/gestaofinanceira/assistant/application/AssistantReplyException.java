package com.emanudev.gestaofinanceira.assistant.application;

public class AssistantReplyException extends RuntimeException {

    public enum Reason {
        BUSY,
        MISCONFIGURED,
        FAILED
    }

    private final Reason reason;

    public AssistantReplyException(Reason reason, Throwable cause) {
        super("Assistant reply failed: " + reason, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
