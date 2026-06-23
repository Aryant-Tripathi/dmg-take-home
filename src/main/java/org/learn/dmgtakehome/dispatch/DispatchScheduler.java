package org.learn.dmgtakehome.dispatch;

import org.learn.dmgtakehome.channel.provider.OutgoingMessage;
import org.learn.dmgtakehome.common.NotificationState;
import org.learn.dmgtakehome.notification.Notification;
import org.learn.dmgtakehome.notification.NotificationRepository;
import org.learn.dmgtakehome.ratelimit.RateLimitService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Polls the DB for ready work, applies per-tenant fairness and rate limiting, claims each row,
 * and hands it to the {@link Dispatcher}. Single-threaded poller; the slow sends run on pools.
 */
@Component
@ConditionalOnProperty(name = "notification.dispatch.scheduler-enabled", havingValue = "true", matchIfMissing = true)
public class DispatchScheduler {

    private static final Logger log = LoggerFactory.getLogger(DispatchScheduler.class);

    private static final List<NotificationState> READY_STATES = List.of(
            NotificationState.QUEUED,
            NotificationState.SCHEDULED,
            NotificationState.RATE_LIMITED,
            NotificationState.FAILED_TRANSIENT);

    private final NotificationRepository repository;
    private final RateLimitService rateLimitService;
    private final DispatchService dispatchService;
    private final Dispatcher dispatcher;
    private final int batchSize;

    public DispatchScheduler(NotificationRepository repository,
                             RateLimitService rateLimitService,
                             DispatchService dispatchService,
                             Dispatcher dispatcher,
                             DispatchProperties properties) {
        this.repository = repository;
        this.rateLimitService = rateLimitService;
        this.dispatchService = dispatchService;
        this.dispatcher = dispatcher;
        this.batchSize = properties.getDispatch().getBatchSize();
    }

    @Scheduled(fixedDelayString = "${notification.dispatch.poll-interval-ms:1000}")
    public void poll() {
        List<Notification> ready = repository.findReadyForDispatch(
                READY_STATES, Instant.now(), PageRequest.of(0, batchSize));
        if (ready.isEmpty()) {
            return;
        }
        for (Notification n : fairOrder(ready)) {
            if (!rateLimitService.tryAcquire(n.getTenantId(), n.getChannel())) {
                dispatchService.markRateLimited(n.getId());
                continue;
            }
            OutgoingMessage message = dispatchService.claim(n.getId());
            if (message != null) {
                dispatcher.dispatch(message);
            }
        }
        log.debug("Dispatched batch of {} ready notifications", ready.size());
    }

    /**
     * Round-robin interleave across tenants so one high-volume tenant cannot monopolise a
     * channel's pool. Input order (by nextAttemptAt) is preserved within each tenant.
     */
    static List<Notification> fairOrder(List<Notification> ready) {
        Map<Long, List<Notification>> byTenant = new LinkedHashMap<>();
        for (Notification n : ready) {
            byTenant.computeIfAbsent(n.getTenantId(), k -> new ArrayList<>()).add(n);
        }
        List<Notification> ordered = new ArrayList<>(ready.size());
        boolean added = true;
        int round = 0;
        while (added) {
            added = false;
            for (List<Notification> queue : byTenant.values()) {
                if (round < queue.size()) {
                    ordered.add(queue.get(round));
                    added = true;
                }
            }
            round++;
        }
        return ordered;
    }
}
