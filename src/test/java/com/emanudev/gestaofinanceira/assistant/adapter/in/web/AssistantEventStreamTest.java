package com.emanudev.gestaofinanceira.assistant.adapter.in.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantStreamEvent;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

class AssistantEventStreamTest {

    @Test
    void shouldSendHeartbeatsWhileWaitingAndStopAfterDone() {
        Flux<String> slowTokens = Flux.just("a").delayElements(Duration.ofMillis(250));

        List<ServerSentEvent<AssistantStreamEvent>> events = AssistantEventStream
                .of(slowTokens, Duration.ofSeconds(2), Duration.ofMillis(50), "trace-1")
                .collectList()
                .block(Duration.ofSeconds(5));

        assertThat(events).isNotNull();
        assertThat(events).anyMatch(event -> "ping".equals(event.comment()));
        assertThat(events.getLast().event()).isEqualTo("done");
    }

    @Test
    void shouldEmitTimeoutErrorWhenModelGoesSilent() {
        List<ServerSentEvent<AssistantStreamEvent>> events = AssistantEventStream
                .of(Flux.never(), Duration.ofMillis(100), Duration.ofSeconds(10), "trace-2")
                .collectList()
                .block(Duration.ofSeconds(5));

        assertThat(events).hasSize(1);
        assertThat(events.getFirst().event()).isEqualTo("error");
        assertThat(events.getFirst().data()).isEqualTo(new AssistantStreamEvent.Error(
                "ASSISTANT_TIMEOUT",
                "O assistente demorou demais para responder. Tente novamente.",
                "trace-2"));
    }

    @Test
    void shouldCancelUpstreamWhenClientDisconnects() {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        Flux<String> endless = Flux.interval(Duration.ofMillis(10)).map(String::valueOf).doOnCancel(() -> cancelled.set(true));

        AssistantEventStream.of(endless, Duration.ofSeconds(2), Duration.ofSeconds(10), "trace-3")
                .take(3)
                .blockLast(Duration.ofSeconds(5));

        assertThat(cancelled).isTrue();
    }
}
