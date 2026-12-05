package com.emanudev.gestaofinanceira.assistant.adapter.out.ai.tools;

import com.emanudev.gestaofinanceira.shared.application.ActorContext;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.ai.chat.model.ToolContext;

public final class AssistantToolContext {

    static final String ACTOR_KEY = "assistant.actor";
    static final String REMAINING_CALLS_KEY = "assistant.remainingToolCalls";

    private AssistantToolContext() {
    }

    public static Map<String, Object> create(ActorContext actor, int maxToolCalls) {
        return Map.of(ACTOR_KEY, actor, REMAINING_CALLS_KEY, new AtomicInteger(maxToolCalls));
    }

    static ActorContext actor(ToolContext toolContext) {
        if (toolContext != null && toolContext.getContext().get(ACTOR_KEY) instanceof ActorContext actor) {
            return actor;
        }
        throw new AssistantToolException("Contexto do usuário ausente. Consulta não permitida.");
    }

    static boolean consumeCall(ToolContext toolContext) {
        if (toolContext != null && toolContext.getContext().get(REMAINING_CALLS_KEY) instanceof AtomicInteger remaining) {
            return remaining.getAndDecrement() > 0;
        }
        return false;
    }
}
