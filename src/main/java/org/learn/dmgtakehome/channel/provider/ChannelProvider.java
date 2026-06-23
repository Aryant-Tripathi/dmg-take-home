package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;

/**
 * Strategy interface for delivering a message over a specific channel.
 * Real providers (SendGrid, Twilio, FCM, ...) would implement this; the project
 * ships deterministic mock implementations.
 */
public interface ChannelProvider {

    Channel channel();

    DeliveryResult send(OutgoingMessage message);
}
