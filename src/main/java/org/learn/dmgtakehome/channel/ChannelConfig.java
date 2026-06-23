package org.learn.dmgtakehome.channel;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.learn.dmgtakehome.common.BaseEntity;
import org.learn.dmgtakehome.common.Channel;

/** Per-tenant, per-channel enable flag and free-form provider settings. */
@Entity
@Table(name = "channel_config",
        uniqueConstraints = @UniqueConstraint(columnNames = {"tenant_id", "channel"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChannelConfig extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;

    @Column(nullable = false)
    private boolean enabled;

    @Lob
    @Column(name = "settings_json")
    private String settingsJson;
}
