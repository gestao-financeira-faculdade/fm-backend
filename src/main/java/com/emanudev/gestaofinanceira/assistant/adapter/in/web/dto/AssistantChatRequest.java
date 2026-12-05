package com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto;

import com.emanudev.gestaofinanceira.assistant.application.AssistantPrompt;
import com.emanudev.gestaofinanceira.assistant.application.ChatTurn;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.List;

@Schema(description = "Pergunta ao assistente com o histórico recente da conversa")
public record AssistantChatRequest(
        @Schema(description = "Pergunta do usuário", example = "Como está meu caixa hoje?")
        @NotBlank
        @Size(max = 4000)
        String message,

        @Schema(description = "Turnos anteriores da conversa, do mais antigo para o mais recente")
        @Valid
        @Size(max = 40)
        List<AssistantChatTurnRequest> history
) {

    public AssistantPrompt toPrompt() {
        List<ChatTurn> turns = history == null
                ? List.of()
                : history.stream().map(AssistantChatTurnRequest::toTurn).toList();
        return new AssistantPrompt(message, turns);
    }
}
