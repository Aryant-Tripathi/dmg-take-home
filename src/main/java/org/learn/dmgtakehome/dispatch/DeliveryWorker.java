package org.learn.dmgtakehome.dispatch;

import org.learn.dmgtakehome.channel.provider.ChannelProviderRegistry;
import org.learn.dmgtakehome.channel.provider.DeliveryResult;
import org.learn.dmgtakehome.channel.provider.OutgoingMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Performs the actual (slow) provider call for a claimed message, then records the outcome.
 * Runs on a pool thread; deliberately holds no DB transaction across the network call.
 */
@Component
public class DeliveryWorker {

    private static final Logger log = LoggerFactory.getLogger(DeliveryWorker.class);

    private final ChannelProviderRegistry registry;
    private final DispatchService dispatchService;

    public DeliveryWorker(ChannelProviderRegistry registry, DispatchService dispatchService) {
        this.registry = registry;
        this.dispatchService = dispatchService;
    }

    public void deliver(OutgoingMessage message) {
        DeliveryResult result;
        try {
            result = registry.get(message.channel()).send(message);
        } catch (Exception ex) {
            log.warn("Provider error for notification {}: {}", message.notificationId(), ex.getMessage());
            result = DeliveryResult.transient_("provider error: " + ex.getMessage());
        }
        if (result.isOk()) {
            dispatchService.completeSuccess(message.notificationId());
        } else {
            dispatchService.completeFailure(message.notificationId(), result);
        }
    }
}
