package com.emanudev.gestaofinanceira.assistant.application;

import java.util.Objects;

public record ChatTurn(ChatRole role, String content) {

    public ChatTurn {
        Objects.requireNonNull(role, "role must not be null");
        content = content == null ? "" : content;
    }
}
