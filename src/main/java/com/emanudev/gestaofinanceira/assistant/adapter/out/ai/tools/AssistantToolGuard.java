package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.shared.application.ActorContext;
import com.emanudev.gestaofinanceira.shared.domain.exception.ResourceNotFoundException;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.stereotype.Component;

@Component
public class AssistantToolGuard {

    private static final Logger log = LoggerFactory.getLogger(AssistantToolGuard.class);

    public <T> T run(ToolContext toolContext, String toolName, Set<String> allowedRoles, Supplier<T> query) {
        ActorContext actor = AssistantToolContext.actor(toolContext);
        String role = actor.role() == null ? "" : actor.role().toUpperCase(Locale.ROOT);
        if (!allowedRoles.contains(role)) {
            log.atWarn()
                    .addKeyValue("event", "ASSISTANT_TOOL_DENIED")
                    .addKeyValue("tool", toolName)
                    .addKeyValue("user_id", actor.userId())
                    .addKeyValue("role", role)
                    .log("Assistant tool denied for role");
            throw new AssistantToolException("O perfil do usuário não tem permissão para esta consulta.");
        }
        if (!AssistantToolContext.consumeCall(toolContext)) {
            throw new AssistantToolException(
                    "Limite de consultas desta resposta atingido. Responda com os dados já obtidos.");
        }
        log.atInfo()
                .addKeyValue("event", "ASSISTANT_TOOL_CALL")
                .addKeyValue("tool", toolName)
                .addKeyValue("user_id", actor.userId())
                .addKeyValue("role", role)
                .log("Assistant tool executed");
        try {
            return query.get();
        } catch (AssistantToolException ex) {
            throw ex;
        } catch (ResourceNotFoundException ex) {
            throw new AssistantToolException("Registro não encontrado.");
        } catch (RuntimeException ex) {
            log.atError()
                    .setCause(ex)
                    .addKeyValue("event", "ASSISTANT_TOOL_FAILED")
                    .addKeyValue("tool", toolName)
                    .log("Assistant tool failed");
            throw new AssistantToolException("Não foi possível consultar os dados agora.");
        }
    }
}
