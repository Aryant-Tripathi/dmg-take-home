package org.learn.dmgtakehome.report;

import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.notification.Notification;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class ReportDtos {

    private ReportDtos() {
    }

    public record DeliveryItem(
            Long id, Channel channel, String recipient, NotificationState state,
            int attemptCount, String lastError, Instant createdAt) {

        static DeliveryItem from(Notification n) {
            return new DeliveryItem(n.getId(), n.getChannel(), n.getRecipient(), n.getState(),
                    n.getAttemptCount(), n.getLastError(), n.getCreatedAt());
        }
    }

    public record DeliveryReport(
            int page, int size, long total, int totalPages,
            List<DeliveryItem> items,
            Map<NotificationState, Long> summary) {
    }
}
