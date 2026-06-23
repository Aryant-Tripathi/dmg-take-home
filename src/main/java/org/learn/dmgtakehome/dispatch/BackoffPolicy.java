package org.learn.dmgtakehome.dispatch;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/** Exponential backoff with jitter, capped. next(1) is the delay before the second attempt. */
@Component
public class BackoffPolicy {

    private final long baseMs;
    private final long capMs;
    private final long jitterMs;

    public BackoffPolicy(@Value("${notification.retry.base-ms}") long baseMs,
                         @Value("${notification.retry.cap-ms}") long capMs,
                         @Value("${notification.retry.jitter-ms}") long jitterMs) {
        this.baseMs = baseMs;
        this.capMs = capMs;
        this.jitterMs = jitterMs;
    }

    public Duration nextDelay(int attempt) {
        int shift = Math.min(Math.max(attempt - 1, 0), 30);
        long exponential = Math.min(capMs, baseMs * (1L << shift));
        long jitter = jitterMs > 0 ? ThreadLocalRandom.current().nextLong(jitterMs + 1) : 0;
        return Duration.ofMillis(exponential + jitter);
    }
}
