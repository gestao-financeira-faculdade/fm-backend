package com.emanudev.gestaofinanceira.assistant.application;

import java.util.List;

public record AssistantPrompt(String message, List<ChatTurn> history) {

    public AssistantPrompt {
        message = message == null ? "" : message;
        history = history == null ? List.of() : List.copyOf(history);
    }
}
