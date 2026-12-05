package com.emanudev.gestaofinanceira.assistant.adapter.in.web;

import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantChatRequest;
import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantStatusResponse;
import com.emanudev.gestaofinanceira.assistant.adapter.in.web.dto.AssistantStreamEvent;
import com.emanudev.gestaofinanceira.assistant.application.usecase.StreamAssistantReplyUseCase;
import com.emanudev.gestaofinanceira.assistant.config.AssistantProperties;
import com.emanudev.gestaofinanceira.shared.adapter.in.web.CorrelationMdcFilter;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Objects;
import java.util.Optional;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@RestController
public class AssistantController implements AssistantControllerOpenApi {

    private final StreamAssistantReplyUseCase streamReplyUseCase;
    private final AssistantProperties properties;

    public AssistantController(StreamAssistantReplyUseCase streamReplyUseCase, AssistantProperties properties) {
        this.streamReplyUseCase = Objects.requireNonNull(streamReplyUseCase, "streamReplyUseCase must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    @Override
    public ResponseEntity<AssistantStatusResponse> status() {
        return ResponseEntity.ok(new AssistantStatusResponse(streamReplyUseCase.isAvailable(), properties.maxMessageChars()));
    }

    @Override
    public Flux<ServerSentEvent<AssistantStreamEvent>> chat(AssistantChatRequest request, HttpServletResponse response) {
        Flux<String> tokens = streamReplyUseCase.execute(request.toPrompt());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        return AssistantEventStream.of(
                tokens,
                properties.streamIdleTimeout(),
                properties.heartbeatInterval(),
                currentTraceId()
        );
    }

    private static String currentTraceId() {
        return Optional.ofNullable(MDC.get("traceId"))
                .or(() -> Optional.ofNullable(MDC.get(CorrelationMdcFilter.MDC_CORRELATION_ID)))
                .orElse("N/A");
    }
}
