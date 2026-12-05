package com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Disponibilidade do assistente neste ambiente")
public record AssistantStatusResponse(
        @Schema(description = "Indica se o assistente está habilitado") boolean available,
        @Schema(description = "Tamanho máximo da pergunta em caracteres") int maxMessageChars
) {
}
