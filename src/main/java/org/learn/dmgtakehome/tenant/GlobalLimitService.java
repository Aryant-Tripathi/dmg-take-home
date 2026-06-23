package org.learn.dmgtakehome.tenant;

import jakarta.validation.constraints.Min;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class GlobalLimitService {

    private final GlobalLimitRepository repository;

    public GlobalLimitService(GlobalLimitRepository repository) {
        this.repository = repository;
    }

    public record GlobalLimitDto(
            @Min(1) int maxRatePerSecCeiling,
            @Min(1) int maxBurstCeiling,
            @Min(0) int maxRetryAttempts) {

        static GlobalLimitDto from(GlobalLimit g) {
            return new GlobalLimitDto(g.getMaxRatePerSecCeiling(), g.getMaxBurstCeiling(),
                    g.getMaxRetryAttempts());
        }
    }

    @Transactional(readOnly = true)
    public GlobalLimitDto get() {
        return GlobalLimitDto.from(current());
    }

    @Transactional
    public GlobalLimitDto update(GlobalLimitDto dto) {
        GlobalLimit g = current();
        g.setMaxRatePerSecCeiling(dto.maxRatePerSecCeiling());
        g.setMaxBurstCeiling(dto.maxBurstCeiling());
        g.setMaxRetryAttempts(dto.maxRetryAttempts());
        return GlobalLimitDto.from(repository.save(g));
    }

    /** The single global-limit row, lazily created with conservative defaults if absent. */
    @Transactional
    public GlobalLimit current() {
        return repository.findTopByOrderByIdAsc().orElseGet(() ->
                repository.save(GlobalLimit.builder()
                        .maxRatePerSecCeiling(1000)
                        .maxBurstCeiling(2000)
                        .maxRetryAttempts(5)
                        .build()));
    }
}
