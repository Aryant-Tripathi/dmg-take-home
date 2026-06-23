package org.learn.dmgtakehome.ratelimit;

import org.learn.dmgtakehome.common.Channel;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface RateLimitPolicyRepository extends JpaRepository<RateLimitPolicy, Long> {
    Optional<RateLimitPolicy> findByTenantIdAndChannel(Long tenantId, Channel channel);

    List<RateLimitPolicy> findByTenantId(Long tenantId);
}
