package org.learn.dmgtakehome.dispatch;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.learn.dmgtakehome.channel.provider.OutgoingMessage;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.dispatch.DispatchProperties.PoolSpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Default dispatcher: one bounded {@link ThreadPoolExecutor} per channel. A full queue applies
 * back-pressure via CallerRunsPolicy (the poller thread runs the task) so work is never dropped.
 */
@Component
@ConditionalOnProperty(name = "notification.dispatch.mode", havingValue = "inprocess", matchIfMissing = true)
public class InProcessDispatcher implements Dispatcher {

    private static final Logger log = LoggerFactory.getLogger(InProcessDispatcher.class);

    private final DispatchProperties properties;
    private final DeliveryWorker worker;
    private final Map<Channel, ThreadPoolExecutor> pools = new EnumMap<>(Channel.class);

    public InProcessDispatcher(DispatchProperties properties, DeliveryWorker worker) {
        this.properties = properties;
        this.worker = worker;
    }

    @PostConstruct
    void init() {
        for (Channel channel : Channel.values()) {
            pools.put(channel, build(channel, properties.poolFor(channel)));
        }
        log.info("InProcessDispatcher started with bounded pools per channel");
    }

    private ThreadPoolExecutor build(Channel channel, PoolSpec spec) {
        AtomicInteger seq = new AtomicInteger();
        ThreadPoolExecutor executor = new ThreadPoolExecutor(
                spec.getCore(), spec.getMax(), 60, TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(spec.getQueueCapacity()),
                r -> {
                    Thread t = new Thread(r, "dispatch-" + channel.name().toLowerCase() + "-" + seq.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
        executor.allowCoreThreadTimeOut(true);
        return executor;
    }

    @Override
    public void dispatch(OutgoingMessage message) {
        pools.get(message.channel()).execute(() -> worker.deliver(message));
    }

    @PreDestroy
    void shutdown() {
        pools.values().forEach(ThreadPoolExecutor::shutdown);
    }
}
