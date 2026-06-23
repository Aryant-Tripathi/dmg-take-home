package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;

/** Immutable message handed to a ChannelProvider for delivery. */
public record OutgoingMessage(
        Long notificationId,
        Long tenantId,
        Channel channel,
        String recipient,
        String subject,
        String body) {
}
