package org.learn.dmgtakehome.channel.provider;

import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.error.ApiException;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Resolves the ChannelProvider for a channel (Factory/Registry pattern). */
@Component
public class ChannelProviderRegistry {

    private final Map<Channel, ChannelProvider> providers = new EnumMap<>(Channel.class);

    public ChannelProviderRegistry(List<ChannelProvider> all) {
        for (ChannelProvider provider : all) {
            providers.put(provider.channel(), provider);
        }
    }

    public ChannelProvider get(Channel channel) {
        ChannelProvider provider = providers.get(channel);
        if (provider == null) {
            throw ApiException.unprocessable("No provider registered for channel: " + channel);
        }
        return provider;
    }
}
