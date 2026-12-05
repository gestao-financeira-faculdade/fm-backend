package com.emanudev.gestaofinanceira.assistant.adapter.in.web;

import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantStreamEvent;
import com.emanudev.gestaofinanceira.assistant.application.AssistantReplyException;
import java.time.Duration;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

final class AssistantEventStream {

    static final String TOKEN = "token";
    static final String DONE = "done";
    static final String ERROR = "error";

    private static final Logger log = LoggerFactory.getLogger(AssistantEventStream.class);

    private AssistantEventStream() {
    }

    static Flux<ServerSentEvent<AssistantStreamEvent>> of(
            Flux<String> tokens,
            Duration idleTimeout,
            Duration heartbeatInterval,
            String traceId
    ) {
        Flux<ServerSentEvent<AssistantStreamEvent>> reply = tokens
                .filter(text -> text != null && !text.isEmpty())
                .map(text -> event(TOKEN, new AssistantStreamEvent.Token(text)))
                .concatWith(Mono.fromSupplier(() -> event(DONE, new AssistantStreamEvent.Done())))
                .timeout(idleTimeout)
                .onErrorResume(error -> Mono.just(event(ERROR, toError(error, traceId))));

        Flux<ServerSentEvent<AssistantStreamEvent>> heartbeats = Flux.interval(heartbeatInterval, heartbeatInterval)
                .map(tick -> ServerSentEvent.<AssistantStreamEvent>builder().comment("ping").build());

        return Flux.merge(reply, heartbeats)
                .takeUntil(AssistantEventStream::isTerminal)
                .doOnCancel(() -> log.atInfo()
                        .addKeyValue("event", "ASSISTANT_STREAM_CANCELLED")
                        .addKeyValue("trace_id", traceId)
                        .log("Assistant stream cancelled by the client"));
    }

    private static boolean isTerminal(ServerSentEvent<AssistantStreamEvent> event) {
        return DONE.equals(event.event()) || ERROR.equals(event.event());
    }

    private static ServerSentEvent<AssistantStreamEvent> event(String name, AssistantStreamEvent data) {
        return ServerSentEvent.<AssistantStreamEvent>builder(data).event(name).build();
    }

    static AssistantStreamEvent.Error toError(Throwable error, String traceId) {
        AssistantStreamEvent.Error mapped = switch (error) {
            case TimeoutException ignored -> new AssistantStreamEvent.Error(
                    "ASSISTANT_TIMEOUT",
                    "A resposta demorou demais para chegar. Tente novamente.",
                    traceId);
            case AssistantReplyException reply when reply.reason() == AssistantReplyException.Reason.BUSY ->
                    new AssistantStreamEvent.Error(
                            "ASSISTANT_BUSY",
                            "O serviço de IA está sobrecarregado no momento. Tente novamente em instantes.",
                            traceId);
            case AssistantReplyException reply when reply.reason() == AssistantReplyException.Reason.MISCONFIGURED ->
                    new AssistantStreamEvent.Error(
                            "ASSISTANT_UNAVAILABLE",
                            "O serviço de respostas está temporariamente indisponível.",
                            traceId);
            default -> new AssistantStreamEvent.Error(
                    "ASSISTANT_FAILURE",
                    "Não foi possível concluir a resposta. Tente novamente.",
                    traceId);
        };
        log.atError()
                .setCause(error)
                .addKeyValue("event", "ASSISTANT_STREAM_FAILED")
                .addKeyValue("error_code", mapped.code())
                .addKeyValue("trace_id", traceId)
                .log("Assistant stream failed");
        return mapped;
    }
}
