package org.learn.dmgtakehome.channel;

import jakarta.validation.constraints.NotNull;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.error.ApiException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ChannelConfigService {

    private final ChannelConfigRepository repository;

    public ChannelConfigService(ChannelConfigRepository repository) {
        this.repository = repository;
    }

    public record ChannelConfigDto(@NotNull Boolean enabled, String settings) {
        static ChannelConfigDto from(ChannelConfig c) {
            return new ChannelConfigDto(c.isEnabled(), c.getSettingsJson());
        }
    }

    @Transactional(readOnly = true)
    public ChannelConfigDto get(Long tenantId, Channel channel) {
        return repository.findByTenantIdAndChannel(tenantId, channel)
                .map(ChannelConfigDto::from)
                .orElse(new ChannelConfigDto(false, "{}"));
    }

    @Transactional
    public ChannelConfigDto upsert(Long tenantId, Channel channel, ChannelConfigDto dto) {
        ChannelConfig config = repository.findByTenantIdAndChannel(tenantId, channel)
                .orElseGet(() -> ChannelConfig.builder()
                        .tenantId(tenantId)
                        .channel(channel)
                        .build());
        config.setEnabled(dto.enabled());
        config.setSettingsJson(dto.settings() == null ? "{}" : dto.settings());
        return ChannelConfigDto.from(repository.save(config));
    }

    /** Used by the dispatch path to reject sends on disabled channels. */
    @Transactional(readOnly = true)
    public void requireEnabled(Long tenantId, Channel channel) {
        boolean enabled = repository.findByTenantIdAndChannel(tenantId, channel)
                .map(ChannelConfig::isEnabled)
                .orElse(false);
        if (!enabled) {
            throw ApiException.unprocessable("Channel not enabled for tenant: " + channel);
        }
    }
}
