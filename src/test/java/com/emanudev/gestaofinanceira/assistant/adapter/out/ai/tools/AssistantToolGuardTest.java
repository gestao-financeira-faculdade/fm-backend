package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.emanudev.gestaofinanceira.assistant.AssistantTestFixtures;
import com.emanudev.gestaofinanceira.shared.domain.exception.ResourceNotFoundException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

class AssistantToolGuardTest {

    private final AssistantToolGuard guard = new AssistantToolGuard();

    @Test
    void shouldRunQueryForAllowedRole() {
        ToolContext context = context("ANALISTA", 2);

        String result = guard.run(context, "test", AssistantToolSet.ALL_ROLES, () -> "ok");

        assertThat(result).isEqualTo("ok");
    }

    @Test
    void shouldDenyRoleOutsideAllowedSet() {
        ToolContext context = context("ANALISTA", 2);

        assertThatThrownBy(() -> guard.run(context, "audit", Set.of("ADMIN", "AUDITOR"), () -> "segredo"))
                .isInstanceOf(AssistantToolException.class)
                .hasMessageContaining("permissão");
    }

    @Test
    void shouldDenyWhenActorIsMissing() {
        ToolContext context = new ToolContext(Map.of());

        assertThatThrownBy(() -> guard.run(context, "test", AssistantToolSet.ALL_ROLES, () -> "x"))
                .isInstanceOf(AssistantToolException.class);
    }

    @Test
    void shouldStopAfterToolCallBudgetIsSpent() {
        ToolContext context = context("ADMIN", 1);
        guard.run(context, "first", AssistantToolSet.ALL_ROLES, () -> "ok");

        assertThatThrownBy(() -> guard.run(context, "second", AssistantToolSet.ALL_ROLES, () -> "ok"))
                .isInstanceOf(AssistantToolException.class)
                .hasMessageContaining("Limite de consultas");
    }

    @Test
    void shouldHideInternalErrorDetails() {
        ToolContext context = context("ADMIN", 2);

        assertThatThrownBy(() -> guard.run(context, "test", AssistantToolSet.ALL_ROLES, () -> {
            throw new IllegalStateException("relation \"users\" password_hash leaked");
        }))
                .isInstanceOf(AssistantToolException.class)
                .hasMessage("Não foi possível consultar os dados agora.");
    }

    @Test
    void shouldTranslateNotFound() {
        ToolContext context = context("ADMIN", 2);

        assertThatThrownBy(() -> guard.run(context, "test", AssistantToolSet.ALL_ROLES, () -> {
            throw new ResourceNotFoundException("FinancialEntry", UUID.randomUUID());
        }))
                .isInstanceOf(AssistantToolException.class)
                .hasMessage("Registro não encontrado.");
    }

    private static ToolContext context(String role, int maxCalls) {
        return new ToolContext(AssistantToolContext.create(AssistantTestFixtures.actor(role), maxCalls));
    }
}
