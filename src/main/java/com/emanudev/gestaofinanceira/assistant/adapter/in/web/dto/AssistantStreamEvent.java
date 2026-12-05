package com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto;

public sealed interface AssistantStreamEvent {

    record Token(String text) implements AssistantStreamEvent {
    }

    record Done() implements AssistantStreamEvent {
    }

    record Error(String code, String message, String traceId) implements AssistantStreamEvent {
    }
}
