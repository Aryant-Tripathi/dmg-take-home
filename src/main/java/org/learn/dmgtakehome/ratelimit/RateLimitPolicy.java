package org.learn.dmgtakehome.ratelimit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.learn.dmgtakehome.common.BaseEntity;
import org.learn.dmgtakehome.common.Channel;

/** Per-tenant, per-channel rate configuration. Must stay within the global ceiling. */
@Entity
@Table(name = "rate_limit_policy",
        uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "channel"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RateLimitPolicy extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;

    @Column(name = "rate_per_sec", nullable = false)
    private int ratePerSec;

    @Column(nullable = false)
    private int burst;
}
