package org.learn.dmgtakehome.channel;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ChannelConfigRepository extends JpaRepository<ChannelConfig, Long> {
    Optional<ChannelConfig> findByTenantIdAndChannel(Long tenantId, Channel channel);
}
