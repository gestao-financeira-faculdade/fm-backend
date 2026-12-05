package com.emanudev.gestaofinanceira.assistant.adapter.out.persistence;

import com.emanudev.gestaofinanceira.assistant.application.port.out.AssistantRateLimitPort;
import com.emanudev.gestaofinanceira.assistant.config.AssistantProperties;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RedisAssistantRateLimitAdapter implements AssistantRateLimitPort {

    private static final Logger log = LoggerFactory.getLogger(RedisAssistantRateLimitAdapter.class);

    static final String KEY_PREFIX = "assistant:requests:user:";

    private final StringRedisTemplate redisTemplate;
    private final int maxRequests;
    private final Duration window;

    public RedisAssistantRateLimitAdapter(StringRedisTemplate redisTemplate, AssistantProperties properties) {
        this.redisTemplate = Objects.requireNonNull(redisTemplate, "redisTemplate must not be null");
        this.maxRequests = properties.rateLimit().maxRequests();
        this.window = properties.rateLimit().window();
    }

    @Override
    public Optional<Duration> tryAcquire(UUID userId) {
        String key = KEY_PREFIX + userId;
        try {
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, window);
            }
            if (count == null || count <= maxRequests) {
                return Optional.empty();
            }
            Long ttlSeconds = redisTemplate.getExpire(key);
            if (ttlSeconds == null || ttlSeconds < 0) {
                redisTemplate.expire(key, window);
                return Optional.of(window);
            }
            return Optional.of(Duration.ofSeconds(Math.max(1L, ttlSeconds)));
        } catch (DataAccessException ex) {
            log.atWarn()
                    .addKeyValue("event", "ASSISTANT_RATE_LIMIT_UNAVAILABLE")
                    .log("Rate limit store unavailable, allowing assistant request");
            return Optional.empty();
        }
    }
}
