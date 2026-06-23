package org.learn.dmgtakehome.notification.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import org.learn.dmgtakehome.audit.AuditEvent;
import org.learn.dmgtakehome.common.AuditEventType;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.notification.Notification;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class NotificationDtos {

    private NotificationDtos() {
    }

    public record SubmitRequest(
            @NotNull Channel channel,
            @NotEmpty List<String> recipients,
            Long templateId,
            String subject,
            String rawBody,
            Map<String, String> variables,
            Instant scheduledAt,
            String idempotencyKey) {
    }

    public record NotificationView(
            Long id, String recipient, Channel channel, NotificationState state,
            int attemptCount, String lastError, Instant scheduledAt, Instant createdAt) {

        public static NotificationView from(Notification n) {
            return new NotificationView(n.getId(), n.getRecipient(), n.getChannel(), n.getState(),
                    n.getAttemptCount(), n.getLastError(), n.getScheduledAt(), n.getCreatedAt());
        }
    }

    public record BatchResponse(String batchId, List<NotificationView> notifications) {
    }

    public record AuditView(
            AuditEventType eventType, NotificationState fromState, NotificationState toState,
            Integer attemptNo, String message, Instant createdAt) {

        public static AuditView from(AuditEvent e) {
            return new AuditView(e.getEventType(), e.getFromState(), e.getToState(),
                    e.getAttemptNo(), e.getMessage(), e.getCreatedAt());
        }
    }

    public record NotificationDetail(NotificationView notification, List<AuditView> history) {
    }
}
