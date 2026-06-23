package org.learn.dmgtakehome.ratelimit;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.error.ApiException;
import org.learn.dmgtakehome.tenant.GlobalLimit;
import org.learn.dmgtakehome.tenant.GlobalLimitService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class RateLimitPolicyService {

    private final RateLimitPolicyRepository repository;
    private final GlobalLimitService globalLimitService;
    private final int defaultRatePerSec;
    private final int defaultBurst;

    public RateLimitPolicyService(RateLimitPolicyRepository repository,
                                  GlobalLimitService globalLimitService,
                                  @Value("${notification.rate-limit.default-rate-per-sec}") int defaultRatePerSec,
                                  @Value("${notification.rate-limit.default-burst}") int defaultBurst) {
        this.repository = repository;
        this.globalLimitService = globalLimitService;
        this.defaultRatePerSec = defaultRatePerSec;
        this.defaultBurst = defaultBurst;
    }

    public record RateLimitDto(
            @NotNull Channel channel,
            @Min(1) int ratePerSec,
            @Min(1) int burst) {

        static RateLimitDto from(RateLimitPolicy p) {
            return new RateLimitDto(p.getChannel(), p.getRatePerSec(), p.getBurst());
        }
    }

    @Transactional(readOnly = true)
    public List<RateLimitDto> list(Long tenantId) {
        return repository.findByTenantId(tenantId).stream().map(RateLimitDto::from).toList();
    }

    @Transactional
    public RateLimitDto upsert(Long tenantId, RateLimitDto dto) {
        GlobalLimit ceiling = globalLimitService.current();
        if (dto.ratePerSec() > ceiling.getMaxRatePerSecCeiling()) {
            throw ApiException.unprocessable("ratePerSec exceeds global ceiling of "
                    + ceiling.getMaxRatePerSecCeiling());
        }
        if (dto.burst() > ceiling.getMaxBurstCeiling()) {
            throw ApiException.unprocessable("burst exceeds global ceiling of "
                    + ceiling.getMaxBurstCeiling());
        }
        RateLimitPolicy policy = repository.findByTenantIdAndChannel(tenantId, dto.channel())
                .orElseGet(() -> RateLimitPolicy.builder()
                        .tenantId(tenantId)
                        .channel(dto.channel())
                        .build());
        policy.setRatePerSec(dto.ratePerSec());
        policy.setBurst(dto.burst());
        return RateLimitDto.from(repository.save(policy));
    }

    /** Effective policy for (tenant, channel), falling back to configured defaults. */
    @Transactional(readOnly = true)
    public RateLimitDto effective(Long tenantId, Channel channel) {
        return repository.findByTenantIdAndChannel(tenantId, channel)
                .map(RateLimitDto::from)
                .orElse(new RateLimitDto(channel, defaultRatePerSec, defaultBurst));
    }
}
