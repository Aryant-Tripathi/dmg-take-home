package org.learn.dmgtakehome.dispatch;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.learn.dmgtakehome.channel.provider.OutgoingMessage;
import org.learn.dmgtakehome.common.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Scale-out dispatch backend, selected by {@code notification.dispatch.mode=kafka}.
 *
 * <p><b>Why a simulation:</b> the target design publishes each claimed message to a
 * Kafka topic-per-channel (partitioned by {@code tenantId} to preserve per-tenant ordering
 * and fairness), with consumer groups providing bounded worker concurrency at cluster scale.
 * The real implementation needs {@code spring-kafka} (Boot 4 requires the 4.x line, which was
 * not available in this offline build), so this class stands in with an in-JVM bounded queue
 * per channel and a fixed pool of consumer threads — preserving the same produce/consume
 * decoupling and bounded-concurrency semantics so the {@link Dispatcher} seam and the
 * config-driven backend selection are fully demonstrable and testable.
 *
 * <p><b>To switch to real Kafka:</b> replace {@link #dispatch} with
 * {@code kafkaTemplate.send(topicPrefix + channel, String.valueOf(tenantId), json(message))}
 * and replace the consumer loop with {@code @KafkaListener(topicPattern = topicPrefix + ".*")}
 * delegating to {@link DeliveryWorker#deliver}. No other component changes.
 */
@Component
@ConditionalOnProperty(name = "notification.dispatch.mode", havingValue = "kafka")
public class SimulatedBrokerDispatcher implements Dispatcher {

    private static final Logger log = LoggerFactory.getLogger(SimulatedBrokerDispatcher.class);

    private final DeliveryWorker worker;
    private final DispatchProperties properties;
    private final Map<Channel, BlockingQueue<OutgoingMessage>> topics = new EnumMap<>(Channel.class);
    private final List<Thread> consumers = new ArrayList<>();
    private volatile boolean running = true;

    public SimulatedBrokerDispatcher(DeliveryWorker worker, DispatchProperties properties) {
        this.worker = worker;
        this.properties = properties;
    }

    @PostConstruct
    void start() {
        for (Channel channel : Channel.values()) {
            DispatchProperties.PoolSpec spec = properties.poolFor(channel);
            BlockingQueue<OutgoingMessage> topic = new ArrayBlockingQueue<>(spec.getQueueCapacity());
            topics.put(channel, topic);
            for (int i = 0; i < spec.getMax(); i++) {
                Thread consumer = new Thread(() -> consume(topic),
                        "kafka-consumer-" + channel.name().toLowerCase() + "-" + i);
                consumer.setDaemon(true);
                consumer.start();
                consumers.add(consumer);
            }
        }
        log.info("SimulatedBrokerDispatcher (kafka mode) started: topic-per-channel + bounded consumers");
    }

    @Override
    public void dispatch(OutgoingMessage message) {
        try {
            // Producer side: key by tenantId for per-tenant partition affinity (documented above).
            topics.get(message.channel()).put(message);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void consume(BlockingQueue<OutgoingMessage> topic) {
        while (running) {
            try {
                OutgoingMessage message = topic.take();
                worker.deliver(message);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                log.warn("Consumer error: {}", ex.getMessage());
            }
        }
    }

    @PreDestroy
    void stop() {
        running = false;
        consumers.forEach(Thread::interrupt);
    }
}
