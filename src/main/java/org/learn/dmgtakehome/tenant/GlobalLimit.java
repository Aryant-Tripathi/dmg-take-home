package org.learn.dmgtakehome.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.learn.dmgtakehome.common.BaseEntity;

/** Platform-admin managed global guardrails. Single logical row. */
@Entity
@Table(name = "global_limit")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GlobalLimit extends BaseEntity {

    @Column(name = "max_rate_per_sec_ceiling", nullable = false)
    private int maxRatePerSecCeiling;

    @Column(name = "max_burst_ceiling", nullable = false)
    private int maxBurstCeiling;

    @Column(name = "max_retry_attempts", nullable = false)
    private int maxRetryAttempts;
}
