package org.learn.dmgtakehome.it;

import org.junit.jupiter.api.Test;
import org.learn.dmgtakehome.channel.provider.OutgoingMessage;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.dispatch.DispatchService;
import org.learn.dmgtakehome.notification.Notification;
import org.learn.dmgtakehome.notification.NotificationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The poller is disabled here so the test drives claim() directly: two workers racing to claim
 * the same row must yield exactly one winner -> the no-duplicate-delivery guarantee.
 */
@TestPropertySource(properties = {
        "notification.dispatch.scheduler-enabled=false"
})
class ClaimConcurrencyIT extends AbstractIT {

    @Autowired NotificationRepository repository;
    @Autowired DispatchService dispatchService;

    @Test
    void concurrentClaims_yieldExactlyOneWinner() throws Exception {
        Notification n = repository.save(Notification.builder()
                .tenantId(1L)
                .channel(Channel.EMAIL)
                .recipient("race@x.com")
                .renderedBody("hi")
                .state(NotificationState.QUEUED)
                .attemptCount(0)
                .maxAttempts(5)
                .batchId("race-batch")
                .nextAttemptAt(Instant.now())
                .idempotencyKey("race-key")
                .build());
        long id = n.getId();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        Callable<OutgoingMessage> claim = () -> dispatchService.claim(id);
        Future<OutgoingMessage> a = pool.submit(claim);
        Future<OutgoingMessage> b = pool.submit(claim);
        OutgoingMessage ra = a.get();
        OutgoingMessage rb = b.get();
        pool.shutdown();

        long winners = (ra != null ? 1 : 0) + (rb != null ? 1 : 0);
        assertThat(winners).isEqualTo(1);
        assertThat(repository.findById(id).orElseThrow().getState()).isEqualTo(NotificationState.SENDING);
        assertThat(repository.findById(id).orElseThrow().getAttemptCount()).isEqualTo(1);
    }
}
