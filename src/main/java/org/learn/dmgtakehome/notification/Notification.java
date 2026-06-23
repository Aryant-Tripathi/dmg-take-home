package org.learn.dmgtakehome.notification;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.learn.dmgtakehome.common.BaseEntity;
import org.learn.dmgtakehome.common.Channel;
import org.learn.dmgtakehome.common.NotificationState;

import java.time.Instant;

/**
 * The delivery unit: one row per recipient. Doubles as the transactional outbox / work queue —
 * a row is "ready" when its state is dispatchable and next_attempt_at &lt;= now.
 * See docs/03-LLD.md sections 1 and 2.
 */
@Entity
@Table(name = "notification",
        indexes = {
                @Index(name = "idx_notif_state_next", columnList = "state, next_attempt_at"),
                @Index(name = "idx_notif_tenant_channel_created", columnList = "tenant_id, channel, created_at")
        },
        uniqueConstraints = @UniqueConstraint(name = "uq_notif_tenant_idem",
                columnNames = {"tenant_id", "idempotency_key"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification extends BaseEntity {

    @Column(name = "tenant_id", nullable = false)
    private Long tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Channel channel;

    @Column(nullable = false, length = 320)
    private String recipient;

    @Column(name = "template_id")
    private Long templateId;

    @Lob
    @Column(name = "variables_json")
    private String variablesJson;

    @Column(name = "rendered_subject", length = 500)
    private String renderedSubject;

    @Lob
    @Column(name = "rendered_body")
    private String renderedBody;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationState state;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "max_attempts", nullable = false)
    private int maxAttempts;

    /** Identifies a logical batch (multi-recipient submit). */
    @Column(name = "batch_id", length = 60)
    private String batchId;

    @Column(name = "scheduled_at")
    private Instant scheduledAt;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "idempotency_key", nullable = false, length = 120)
    private String idempotencyKey;

    @Version
    private Long version;
}
