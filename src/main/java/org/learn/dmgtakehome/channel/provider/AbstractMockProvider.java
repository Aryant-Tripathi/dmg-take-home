package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Base mock provider: simulates network latency and a configurable mix of
 * transient/permanent failures so retry and backoff paths are exercisable.
 */
public abstract class AbstractMockProvider implements ChannelProvider {

    private static final Logger log = LoggerFactory.getLogger(AbstractMockProvider.class);

    private final Channel channel;
    private final MockProviderProperties props;

    protected AbstractMockProvider(Channel channel, MockProviderProperties props) {
        this.channel = channel;
        this.props = props;
    }

    @Override
    public Channel channel() {
        return channel;
    }

    @Override
    public DeliveryResult send(OutgoingMessage message) {
        if (props.latencyMs() > 0) {
            try {
                Thread.sleep(props.latencyMs());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return DeliveryResult.transient_("interrupted");
            }
        }
        double roll = ThreadLocalRandom.current().nextDouble();
        if (roll < props.permanentFailureRate()) {
            return DeliveryResult.permanent("simulated permanent failure");
        }
        if (roll < props.permanentFailureRate() + props.failureRate()) {
            return DeliveryResult.transient_("simulated transient failure");
        }
        log.debug("[{}] delivered to {}", channel, message.recipient());
        return DeliveryResult.ok();
    }
}
