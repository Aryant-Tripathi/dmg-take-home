package org.learn.dmgtakehome.dispatch;

import org.learn.dmgtakehome.audit.AuditService;
import org.learn.dmgtakehome.channel.provider.DeliveryResult;
import org.learn.dmgtakehome.channel.provider.OutgoingMessage;
import org.learn.dmgtakehome.common.AuditEventType;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.notification.Notification;
import org.learn.dmgtakehome.notification.NotificationRepository;
import org.learn.dmgtakehome.notification.StateMachine;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Transactional state transitions for the dispatch lifecycle. The slow provider call happens
 * outside these methods (in {@link DeliveryWorker}); these only mutate persistent state.
 *
 * <p>No-duplicate-delivery guarantee: a unit is claimed to SENDING via a single conditional
 * UPDATE (so only one claimer can win), and completion only proceeds when the row is still
 * SENDING — so an already SENT unit can never be delivered twice, even if a duplicate work
 * item is processed.
 */
@Service
public class DispatchService {

    private final NotificationRepository repository;
    private final StateMachine stateMachine;
    private final AuditService auditService;
    private final BackoffPolicy backoffPolicy;
    private final long rateLimitedRequeueMs;

    public DispatchService(NotificationRepository repository,
                           StateMachine stateMachine,
                           AuditService auditService,
                           BackoffPolicy backoffPolicy,
                           DispatchProperties properties) {
        this.repository = repository;
        this.stateMachine = stateMachine;
        this.auditService = auditService;
        this.backoffPolicy = backoffPolicy;
        this.rateLimitedRequeueMs = properties.getRateLimit().getRateLimitedRequeueMs();
    }

    private static final List<NotificationState> DISPATCHABLE = List.of(
            NotificationState.QUEUED, NotificationState.SCHEDULED,
            NotificationState.RATE_LIMITED, NotificationState.FAILED_TRANSIENT);

    /** Claims a ready row to SENDING and returns the message to deliver, or null if not claimable. */
    @Transactional
    public OutgoingMessage claim(Long id) {
        int claimed = repository.claimToSending(id, NotificationState.SENDING, DISPATCHABLE, Instant.now());
        if (claimed == 0) {
            return null; // already taken or no longer dispatchable
        }
        Notification n = repository.findById(id).orElseThrow();
        auditService.record(n, null, NotificationState.SENDING, AuditEventType.ATTEMPT,
                "dispatch attempt " + n.getAttemptCount());
        return new OutgoingMessage(n.getId(), n.getTenantId(), n.getChannel(),
                n.getRecipient(), n.getRenderedSubject(), n.getRenderedBody());
    }

    @Transactional
    public void markRateLimited(Long id) {
        Notification n = repository.findById(id).orElse(null);
        if (n == null || !n.getState().isDispatchable()) {
            return;
        }
        n.setNextAttemptAt(Instant.now().plusMillis(rateLimitedRequeueMs));
        stateMachine.transition(n, NotificationState.RATE_LIMITED, AuditEventType.RATE_LIMITED,
                "rate limited; requeued");
        repository.save(n);
    }

    @Transactional
    public void completeSuccess(Long id) {
        Notification n = repository.findById(id).orElse(null);
        if (n == null || n.getState() != NotificationState.SENDING) {
            return; // guard against duplicate completion
        }
        stateMachine.transition(n, NotificationState.SENT, AuditEventType.ATTEMPT, "provider accepted");
        stateMachine.transition(n, NotificationState.DELIVERED, AuditEventType.STATE_TRANSITION,
                "delivered (simulated receipt)");
        n.setLastError(null);
        repository.save(n);
    }

    @Transactional
    public void completeFailure(Long id, DeliveryResult result) {
        Notification n = repository.findById(id).orElse(null);
        if (n == null || n.getState() != NotificationState.SENDING) {
            return;
        }
        n.setLastError(result.detail());
        boolean exhausted = n.getAttemptCount() >= n.getMaxAttempts();
        if (!result.isTransient() || exhausted) {
            String reason = result.detail() + (exhausted && result.isTransient() ? " (max attempts reached)" : "");
            stateMachine.transition(n, NotificationState.FAILED_PERMANENT, AuditEventType.ATTEMPT, reason);
        } else {
            Duration delay = backoffPolicy.nextDelay(n.getAttemptCount());
            n.setNextAttemptAt(Instant.now().plus(delay));
            stateMachine.transition(n, NotificationState.FAILED_TRANSIENT, AuditEventType.ATTEMPT,
                    result.detail() + "; retry in " + delay.toMillis() + "ms");
        }
        repository.save(n);
    }
}
