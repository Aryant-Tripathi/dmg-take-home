package org.learn.dmgtakehome.dispatch;

import org.junit.jupiter.api.Test;
import org.learn.dmgtakehome.notification.Notification;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DispatchSchedulerFairnessTest {

    private Notification forTenant(long tenantId, long id) {
        Notification n = new Notification();
        n.setTenantId(tenantId);
        n.setId(id);
        return n;
    }

    @Test
    void interleavesAcrossTenantsRoundRobin() {
        // Tenant 1 is noisy (4 rows), tenant 2 has 1 row. Fair order must not bury tenant 2.
        List<Notification> ready = List.of(
                forTenant(1, 1), forTenant(1, 2), forTenant(1, 3), forTenant(1, 4),
                forTenant(2, 5));

        List<Notification> ordered = DispatchScheduler.fairOrder(ready);

        // First two slots cover both tenants (round-robin), so tenant 2 is served in round 1.
        assertThat(ordered.get(0).getTenantId()).isEqualTo(1);
        assertThat(ordered.get(1).getTenantId()).isEqualTo(2);
        assertThat(ordered).hasSize(5);
        assertThat(ordered.stream().map(Notification::getId)).containsExactlyInAnyOrder(1L, 2L, 3L, 4L, 5L);
    }

    @Test
    void preservesOrderWithinTenant() {
        List<Notification> ready = List.of(forTenant(1, 10), forTenant(1, 11), forTenant(1, 12));
        List<Notification> ordered = DispatchScheduler.fairOrder(ready);
        assertThat(ordered.stream().map(Notification::getId)).containsExactly(10L, 11L, 12L);
    }
}
