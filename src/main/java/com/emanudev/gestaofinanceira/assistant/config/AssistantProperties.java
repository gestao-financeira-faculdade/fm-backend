package com.emanudev.gestaofinanceira.assistant.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("app.assistant")
public record AssistantProperties(
        @Min(100) @Max(8000) int maxMessageChars,
        @Min(0) @Max(40) int maxHistoryTurns,
        @Min(0) @Max(40000) int maxHistoryChars,
        @Min(1) @Max(20) int maxToolCalls,
        @NotNull Duration streamIdleTimeout,
        @NotNull Duration heartbeatInterval,
        @NotNull RateLimit rateLimit
) {

    public record RateLimit(@Min(1) int maxRequests, @NotNull Duration window) {
    }
}
