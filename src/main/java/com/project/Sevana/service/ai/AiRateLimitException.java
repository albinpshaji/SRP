package com.project.Sevana.service.ai;

import java.time.Duration;
import java.time.Instant;

public class AiRateLimitException extends IllegalStateException {

    private final Instant retryAt;

    public AiRateLimitException(String message, Instant retryAt) {
        super(message);
        this.retryAt = retryAt;
    }

    public Instant getRetryAt() {
        return retryAt;
    }

    public long getRetryAfterSeconds() {
        if (retryAt == null) {
            return 0;
        }
        return Math.max(1, Duration.between(Instant.now(), retryAt).toSeconds());
    }
}
