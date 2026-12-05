package com.emanudev.gestaofinanceira.assistant.application.usecase;

import com.emanudev.gestaofinanceira.assistant.application.AssistantPrompt;
import com.emanudev.gestaofinanceira.assistant.application.ChatInputGuard;
import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantChatPort;
import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantRateLimitPort;
import com.emanudev.gestaofinanceira.shared.application.ActorContext;
import com.emanudev.gestaofinanceira.shared.application.ActorContextPort;
import com.emanudev.gestaofinanceira.shared.domain.exception.RateLimitExceededException;
import com.emanudev.gestaofinanceira.shared.domain.exception.ServiceUnavailableException;
import com.emanudev.gestaofinanceira.shared.domain.exception.UnauthorizedException;
import java.util.Objects;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

@Service
public class StreamAssistantReplyUseCase {

    private final AssistantChatPort chatPort;
    private final AssistantRateLimitPort rateLimitPort;
    private final ChatInputGuard inputGuard;
    private final ActorContextPort actorContextPort;

    public StreamAssistantReplyUseCase(
            AssistantChatPort chatPort,
            AssistantRateLimitPort rateLimitPort,
            ChatInputGuard inputGuard,
            ActorContextPort actorContextPort
    ) {
        this.chatPort = Objects.requireNonNull(chatPort, "chatPort must not be null");
        this.rateLimitPort = Objects.requireNonNull(rateLimitPort, "rateLimitPort must not be null");
        this.inputGuard = Objects.requireNonNull(inputGuard, "inputGuard must not be null");
        this.actorContextPort = Objects.requireNonNull(actorContextPort, "actorContextPort must not be null");
    }

    public boolean isAvailable() {
        return chatPort.isAvailable();
    }

    public Flux<String> execute(AssistantPrompt prompt) {
        ActorContext actor = actorContextPort.getCurrentActor();
        if (actor.isSystem() || actor.userId() == null) {
            throw new UnauthorizedException("UNAUTHORIZED", "Autenticação obrigatória para usar o assistente.");
        }
        if (!chatPort.isAvailable()) {
            throw new ServiceUnavailableException(
                    "ASSISTANT_UNAVAILABLE",
                    "O assistente não está habilitado neste ambiente."
            );
        }
        AssistantPrompt sanitized = inputGuard.sanitize(prompt);
        rateLimitPort.tryAcquire(actor.userId()).ifPresent(retryAfter -> {
            throw new RateLimitExceededException(
                    "ASSISTANT_RATE_LIMITED",
                    "Você atingiu o limite de perguntas ao assistente. Tente novamente em alguns minutos.",
                    retryAfter
            );
        });
        return chatPort.stream(sanitized, actor);
    }
}
