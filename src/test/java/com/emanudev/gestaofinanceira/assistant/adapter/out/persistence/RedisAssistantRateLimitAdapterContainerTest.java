package com.emanudev.gestaofinanceira.assistant.adapter.out.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.emanudev.gestaofinanceira.assistant.config.AssistantProperties;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.DockerClientFactory;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.utility.DockerImageName;

@EnabledIf("isDockerAvailable")
class RedisAssistantRateLimitAdapterContainerTest {

    private static GenericContainer<?> redis;
    private static LettuceConnectionFactory connectionFactory;
    private static StringRedisTemplate redisTemplate;

    static boolean isDockerAvailable() {
        try {
            return DockerClientFactory.instance().isDockerAvailable();
        } catch (Throwable t) {
            return false;
        }
    }

    @BeforeAll
    static void startRedis() {
        redis = new GenericContainer<>(DockerImageName.parse("redis:7-alpine")).withExposedPorts(6379);
        redis.start();
        connectionFactory = new LettuceConnectionFactory(
                new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        connectionFactory.afterPropertiesSet();
        connectionFactory.start();
        redisTemplate = new StringRedisTemplate(connectionFactory);
    }

    @AfterAll
    static void stopRedis() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
        if (redis != null) {
            redis.stop();
        }
    }

    @Test
    void shouldAllowUpToLimitThenReturnRemainingWindow() {
        RedisAssistantRateLimitAdapter adapter = new RedisAssistantRateLimitAdapter(redisTemplate, properties(2));
        UUID userId = UUID.randomUUID();

        assertThat(adapter.tryAcquire(userId)).isEmpty();
        assertThat(adapter.tryAcquire(userId)).isEmpty();
        Optional<Duration> blocked = adapter.tryAcquire(userId);

        assertThat(blocked).hasValueSatisfying(retryAfter ->
                assertThat(retryAfter).isBetween(Duration.ofSeconds(1), Duration.ofMinutes(10)));
        assertThat(adapter.tryAcquire(UUID.randomUUID())).isEmpty();
    }

    private static AssistantProperties properties(int maxRequests) {
        return new AssistantProperties(2000, 10, 8000, 6, Duration.ofSeconds(45), Duration.ofSeconds(15),
                new AssistantProperties.RateLimit(maxRequests, Duration.ofMinutes(10)));
    }
}
