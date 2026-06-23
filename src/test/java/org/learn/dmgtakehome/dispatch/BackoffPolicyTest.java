package org.learn.dmgtakehome.dispatch;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BackoffPolicyTest {

    private final BackoffPolicy policy = new BackoffPolicy(1000, 30000, 0);

    @Test
    void growsExponentially() {
        assertThat(policy.nextDelay(1).toMillis()).isEqualTo(1000);  // base * 2^0
        assertThat(policy.nextDelay(2).toMillis()).isEqualTo(2000);  // base * 2^1
        assertThat(policy.nextDelay(3).toMillis()).isEqualTo(4000);  // base * 2^2
    }

    @Test
    void capsAtMax() {
        assertThat(policy.nextDelay(20).toMillis()).isEqualTo(30000);
    }

    @Test
    void jitterStaysWithinBounds() {
        BackoffPolicy jittered = new BackoffPolicy(1000, 30000, 500);
        for (int i = 0; i < 100; i++) {
            long ms = jittered.nextDelay(1).toMillis();
            assertThat(ms).isBetween(1000L, 1500L);
        }
    }
}
