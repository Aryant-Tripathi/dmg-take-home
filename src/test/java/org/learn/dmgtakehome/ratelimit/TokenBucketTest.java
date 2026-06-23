package org.learn.dmgtakehome.ratelimit;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TokenBucketTest {

    @Test
    void allowsUpToBurstThenThrottles() {
        TokenBucket bucket = new TokenBucket(0, 5); // no refill, burst of 5
        int granted = 0;
        for (int i = 0; i < 10; i++) {
            if (bucket.tryAcquire()) granted++;
        }
        assertThat(granted).isEqualTo(5);
    }

    @Test
    void refillsOverTime() throws InterruptedException {
        TokenBucket bucket = new TokenBucket(100, 1); // 100 tokens/sec, capacity 1
        assertThat(bucket.tryAcquire()).isTrue();
        assertThat(bucket.tryAcquire()).isFalse();
        Thread.sleep(50); // ~5 tokens refilled, capped at capacity 1
        assertThat(bucket.tryAcquire()).isTrue();
    }

    @Test
    void neverExceedsCapacity() throws InterruptedException {
        TokenBucket bucket = new TokenBucket(1000, 3);
        Thread.sleep(50);
        int granted = 0;
        for (int i = 0; i < 100; i++) {
            if (bucket.tryAcquire()) granted++;
        }
        // Capacity caps the standing balance; a short window cannot grant far beyond capacity.
        assertThat(granted).isLessThanOrEqualTo(10);
        assertThat(granted).isGreaterThanOrEqualTo(3);
    }
}
