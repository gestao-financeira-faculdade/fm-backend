package com.emanudev.gestaofinanceira.assistant.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.emanudev.gestaofinanceira.assistant.AssistantTestFixtures;
import com.emanudev.gestaofinanceira.assistant.application.AssistantPrompt;
import com.emanudev.gestaofinanceira.assistant.application.ChatInputGuard;
import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantChatPort;
import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantRateLimitPort;
import com.emanudev.gestaofinanceira.shared.application.ActorContext;
import com.emanudev.gestaofinanceira.shared.application.ActorContextPort;
import com.emanudev.gestaofinanceira.shared.domain.exception.RateLimitExceededException;
import com.emanudev.gestaofinanceira.shared.domain.exception.ServiceUnavailableException;
import com.emanudev.gestaofinanceira.shared.domain.exception.UnauthorizedException;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import reactor.core.publisher.Flux;

@ExtendWith(MockitoExtension.class)
class StreamAssistantReplyUseCaseTest {

    @Mock
    private AssistantChatPort chatPort;

    @Mock
    private AssistantRateLimitPort rateLimitPort;

    @Mock
    private ActorContextPort actorContextPort;

    private StreamAssistantReplyUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new StreamAssistantReplyUseCase(
                chatPort,
                rateLimitPort,
                new ChatInputGuard(AssistantTestFixtures.properties()),
                actorContextPort
        );
    }

    @Test
    void shouldStreamSanitizedPromptForAuthenticatedUser() {
        ActorContext actor = AssistantTestFixtures.actor("ANALISTA");
        when(actorContextPort.getCurrentActor()).thenReturn(actor);
        when(chatPort.isAvailable()).thenReturn(true);
        when(rateLimitPort.tryAcquire(actor.userId())).thenReturn(Optional.empty());
        when(chatPort.stream(any(), any())).thenReturn(Flux.just("Olá"));

        List<String> tokens = useCase.execute(new AssistantPrompt("  Como está o caixa?  ", List.of()))
                .collectList()
                .block();

        ArgumentCaptor<AssistantPrompt> captor = ArgumentCaptor.forClass(AssistantPrompt.class);
        verify(chatPort).stream(captor.capture(), any());
        assertThat(captor.getValue().message()).isEqualTo("Como está o caixa?");
        assertThat(tokens).containsExactly("Olá");
    }

    @Test
    void shouldRejectWhenAssistantIsDisabled() {
        when(actorContextPort.getCurrentActor()).thenReturn(AssistantTestFixtures.actor("ADMIN"));
        when(chatPort.isAvailable()).thenReturn(false);

        assertThatThrownBy(() -> useCase.execute(new AssistantPrompt("oi", List.of())))
                .isInstanceOf(ServiceUnavailableException.class);
        verify(rateLimitPort, never()).tryAcquire(any());
    }

    @Test
    void shouldRejectWhenRateLimitIsExceeded() {
        ActorContext actor = AssistantTestFixtures.actor("ADMIN");
        when(actorContextPort.getCurrentActor()).thenReturn(actor);
        when(chatPort.isAvailable()).thenReturn(true);
        when(rateLimitPort.tryAcquire(actor.userId())).thenReturn(Optional.of(Duration.ofSeconds(42)));

        assertThatThrownBy(() -> useCase.execute(new AssistantPrompt("oi", List.of())))
                .isInstanceOfSatisfying(RateLimitExceededException.class,
                        ex -> assertThat(ex.getRetryAfter()).isEqualTo(Duration.ofSeconds(42)));
        verify(chatPort, never()).stream(any(), any());
    }

    @Test
    void shouldRejectSystemActor() {
        when(actorContextPort.getCurrentActor()).thenReturn(ActorContext.system());

        assertThatThrownBy(() -> useCase.execute(new AssistantPrompt("oi", List.of())))
                .isInstanceOf(UnauthorizedException.class);
    }
}
