package org.learn.dmgtakehome.report;

import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.notification.Notification;
import org.learn.dmgtakehome.notification.NotificationRepository;
import org.learn.dmgtakehome.report.ReportDtos.DeliveryItem;
import org.learn.dmgtakehome.report.ReportDtos.DeliveryReport;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

@Service
public class ReportService {

    private final NotificationRepository repository;

    public ReportService(NotificationRepository repository) {
        this.repository = repository;
    }

    /**
     * @param tenantId scope; null = platform-wide (platform admin only)
     */
    @Transactional(readOnly = true)
    public DeliveryReport deliveries(Long tenantId, Channel channel, NotificationState state,
                                     Instant from, Instant to, int page, int size) {
        Page<Notification> result = repository.report(tenantId, channel, state, from, to,
                PageRequest.of(page, size));
        Map<NotificationState, Long> summary = new EnumMap<>(NotificationState.class);
        for (Object[] row : repository.summarizeByState(tenantId, channel, from, to)) {
            summary.put((NotificationState) row[0], (Long) row[1]);
        }
        return new DeliveryReport(
                result.getNumber(), result.getSize(), result.getTotalElements(),
                result.getTotalPages(),
                result.getContent().stream().map(DeliveryItem::from).toList(),
                summary);
    }
}
