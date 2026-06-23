package org.learn.dmgtakehome.dispatch;

import org.learn.dmgtakehome.channel.provider.OutgoingMessage;

/**
 * Backend that carries a claimed message to a worker for actual delivery.
 * Implementations are selected by {@code notification.dispatch.mode}:
 * in-process bounded pools (default) or Kafka.
 */
public interface Dispatcher {

    /** Hands a claimed (already SENDING) message off for delivery. */
    void dispatch(OutgoingMessage message);
}
