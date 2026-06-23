package org.learn.dmgtakehome.audit;

import org.learn.dmgtakehome.common.AuditEventType;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.notification.Notification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Writes the append-only audit trail. Never updates or deletes existing events. */
@Service
public class AuditService {

    private final AuditEventRepository repository;

    public AuditService(AuditEventRepository repository) {
        this.repository = repository;
    }

    @Transactional
    public void record(Notification n, NotificationState from, NotificationState to,
                       AuditEventType type, String message) {
        repository.save(AuditEvent.builder()
                .notificationId(n.getId())
                .tenantId(n.getTenantId())
                .eventType(type)
                .fromState(from)
                .toState(to)
                .attemptNo(n.getAttemptCount())
                .channel(n.getChannel())
                .message(message)
                .build());
    }

    @Transactional(readOnly = true)
    public List<AuditEvent> history(Long notificationId) {
        return repository.findByNotificationIdOrderByCreatedAtAsc(notificationId);
    }
}
