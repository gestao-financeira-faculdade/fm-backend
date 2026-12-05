package com.emanudev.gestaofinanceira.assistant.application.port.out;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

public interface AssistantRateLimitPort {

    Optional<Duration> tryAcquire(UUID userId);
}
