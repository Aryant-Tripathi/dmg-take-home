package org.learn.dmgtakehome.ratelimit;

/**
 * Thread-safe token bucket. Tokens refill continuously at {@code ratePerSec} up to
 * {@code capacity} (burst). {@link #tryAcquire()} is non-blocking.
 */
public class TokenBucket {

    private final double ratePerSec;
    private final double capacity;
    private double tokens;
    private long lastRefillNanos;

    public TokenBucket(double ratePerSec, double capacity) {
        this.ratePerSec = ratePerSec;
        this.capacity = capacity;
        this.tokens = capacity;
        this.lastRefillNanos = System.nanoTime();
    }

    public synchronized boolean tryAcquire() {
        refill();
        if (tokens >= 1.0) {
            tokens -= 1.0;
            return true;
        }
        return false;
    }

    private void refill() {
        long now = System.nanoTime();
        double elapsedSeconds = (now - lastRefillNanos) / 1_000_000_000.0;
        if (elapsedSeconds > 0) {
            tokens = Math.min(capacity, tokens + elapsedSeconds * ratePerSec);
            lastRefillNanos = now;
        }
    }

    synchronized double availableTokens() {
        refill();
        return tokens;
    }
}
