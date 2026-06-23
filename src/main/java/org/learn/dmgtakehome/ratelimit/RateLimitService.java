package org.learn.dmgtakehome.ratelimit;

import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.ratelimit.RateLimitPolicyService.RateLimitDto;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Per-(tenant, channel) token-bucket rate limiting. Buckets are created lazily from the
 * effective policy. Single-node (in-memory); a distributed store would be required for
 * multi-instance Kafka deployments (see docs/02-HLD.md section 7).
 */
@Service
public class RateLimitService {

    private final RateLimitPolicyService policyService;
    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();

    public RateLimitService(RateLimitPolicyService policyService) {
        this.policyService = policyService;
    }

    public boolean tryAcquire(Long tenantId, Channel channel) {
        return bucket(tenantId, channel).tryAcquire();
    }

    private TokenBucket bucket(Long tenantId, Channel channel) {
        String key = tenantId + ":" + channel;
        return buckets.computeIfAbsent(key, k -> {
            RateLimitDto policy = policyService.effective(tenantId, channel);
            return new TokenBucket(policy.ratePerSec(), policy.burst());
        });
    }

    /** Drops cached buckets so updated policies take effect (used after policy changes/tests). */
    public void reset() {
        buckets.clear();
    }
}
