package com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto;

import com.emanudev.gestaofinanceira.assistant.application.ChatRole;
import com.emanudev.gestaofinanceira.assistant.application.ChatTurn;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AssistantChatTurnRequest(
        @Schema(description = "Autor do turno", allowableValues = {"USER", "ASSISTANT"})
        @NotNull
        ChatRole role,

        @Schema(description = "Texto do turno")
        @NotNull
        @Size(max = 12000)
        String content
) {

    ChatTurn toTurn() {
        return new ChatTurn(role, content);
    }
}
