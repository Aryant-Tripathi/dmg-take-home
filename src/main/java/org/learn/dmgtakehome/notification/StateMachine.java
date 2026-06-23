package org.learn.dmgtakehome.notification;

import org.learn.dmgtakehome.audit.AuditService;
import org.learn.dmgtakehome.common.AuditEventType;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.common.error.ApiException;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

import static org.learn.dmgtakehome.common.NotificationState.CANCELLED;
import static org.learn.dmgtakehome.common.NotificationState.DELIVERED;
import static org.learn.dmgtakehome.common.NotificationState.FAILED_PERMANENT;
import static org.learn.dmgtakehome.common.NotificationState.FAILED_TRANSIENT;
import static org.learn.dmgtakehome.common.NotificationState.PENDING;
import static org.learn.dmgtakehome.common.NotificationState.QUEUED;
import static org.learn.dmgtakehome.common.NotificationState.RATE_LIMITED;
import static org.learn.dmgtakehome.common.NotificationState.SCHEDULED;
import static org.learn.dmgtakehome.common.NotificationState.SENDING;
import static org.learn.dmgtakehome.common.NotificationState.SENT;

/**
 * Guards and applies delivery state transitions, writing an audit event for each.
 * Transition table mirrors docs/03-LLD.md section 2.
 */
@Component
public class StateMachine {

    private static final Map<NotificationState, Set<NotificationState>> ALLOWED = Map.of(
            PENDING, Set.of(QUEUED, SCHEDULED, CANCELLED),
            SCHEDULED, Set.of(QUEUED, SENDING, RATE_LIMITED, CANCELLED),
            QUEUED, Set.of(SENDING, RATE_LIMITED, CANCELLED),
            RATE_LIMITED, Set.of(QUEUED, SENDING, CANCELLED),
            FAILED_TRANSIENT, Set.of(SENDING, QUEUED, RATE_LIMITED, FAILED_PERMANENT, CANCELLED),
            SENDING, Set.of(SENT, FAILED_TRANSIENT, FAILED_PERMANENT),
            SENT, Set.of(DELIVERED)
    );

    private final AuditService auditService;

    public StateMachine(AuditService auditService) {
        this.auditService = auditService;
    }

    public boolean canTransition(NotificationState from, NotificationState to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    /** Validates the transition, applies it to the entity, and records an audit event. */
    public void transition(Notification n, NotificationState to, AuditEventType type, String message) {
        NotificationState from = n.getState();
        if (from == to) {
            return;
        }
        if (!canTransition(from, to)) {
            throw ApiException.unprocessable("Illegal state transition " + from + " -> " + to);
        }
        n.setState(to);
        auditService.record(n, from, to, type, message);
    }
}
