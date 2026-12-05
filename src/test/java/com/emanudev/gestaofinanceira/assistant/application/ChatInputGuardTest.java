package com.emanudev.gestaofinanceira.assistant.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.emanudev.gestaofinanceira.assistant.AssistantTestFixtures;
import com.emanudev.gestaofinanceira.shared.domain.exception.BusinessRuleViolationException;
import java.util.List;
import org.junit.jupiter.api.Test;

class ChatInputGuardTest {

    private final ChatInputGuard guard = new ChatInputGuard(AssistantTestFixtures.properties());

    @Test
    void shouldRejectBlankMessage() {
        assertThatThrownBy(() -> guard.sanitize(new AssistantPrompt("  \u0000 ", List.of())))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("em branco");
    }

    @Test
    void shouldRejectMessageAboveLimit() {
        assertThatThrownBy(() -> guard.sanitize(new AssistantPrompt("a".repeat(201), List.of())))
                .isInstanceOf(BusinessRuleViolationException.class)
                .hasMessageContaining("200");
    }

    @Test
    void shouldStripControlCharactersButKeepLineBreaks() {
        AssistantPrompt sanitized = guard.sanitize(new AssistantPrompt(" Saldo\u0007 de\nhoje? ", List.of()));

        assertThat(sanitized.message()).isEqualTo("Saldo de\nhoje?");
    }

    @Test
    void shouldKeepOnlyMostRecentTurnsWithinLimits() {
        List<ChatTurn> history = List.of(
                new ChatTurn(ChatRole.USER, "primeira pergunta"),
                new ChatTurn(ChatRole.ASSISTANT, "primeira resposta"),
                new ChatTurn(ChatRole.USER, "segunda"),
                new ChatTurn(ChatRole.ASSISTANT, "resposta dois"),
                new ChatTurn(ChatRole.USER, "terceira"),
                new ChatTurn(ChatRole.ASSISTANT, "resposta três")
        );

        AssistantPrompt sanitized = guard.sanitize(new AssistantPrompt("quarta", history));

        assertThat(sanitized.history()).extracting(ChatTurn::content)
                .containsExactly("segunda", "resposta dois", "terceira", "resposta três");
    }

    @Test
    void shouldDropTurnsBeyondCharacterBudgetAndStartWithUserTurn() {
        List<ChatTurn> history = List.of(
                new ChatTurn(ChatRole.USER, "x".repeat(50)),
                new ChatTurn(ChatRole.ASSISTANT, "y".repeat(30)),
                new ChatTurn(ChatRole.USER, "curta"),
                new ChatTurn(ChatRole.ASSISTANT, "ok")
        );

        AssistantPrompt sanitized = guard.sanitize(new AssistantPrompt("nova", history));

        assertThat(sanitized.history()).extracting(ChatTurn::content).containsExactly("curta", "ok");
        assertThat(sanitized.history().getFirst().role()).isEqualTo(ChatRole.USER);
    }
}
