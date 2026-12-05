package com.emanudev.gestaofinanceira.assistant;

import com.emanudev.gestaofinanceira.assistant.config.AssistantProperties;
import com.emanudev.gestaofinanceira.shared.application.ActorContext;
import java.time.Duration;
import java.util.UUID;

public final class AssistantTestFixtures {

    public static final UUID USER_ID = UUID.fromString("0195f000-0000-7000-8000-000000000002");

    private AssistantTestFixtures() {
    }

    public static AssistantProperties properties() {
        return new AssistantProperties(
                200,
                4,
                60,
                3,
                Duration.ofSeconds(5),
                Duration.ofSeconds(15),
                new AssistantProperties.RateLimit(20, Duration.ofMinutes(10))
        );
    }

    public static ActorContext actor(String role) {
        return ActorContext.user(USER_ID, "Analista Financeiro", role, "127.0.0.1");
    }
}
