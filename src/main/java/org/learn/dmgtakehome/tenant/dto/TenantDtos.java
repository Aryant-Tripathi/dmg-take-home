package org.learn.dmgtakehome.tenant.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.learn.dmgtakehome.common.TenantStatus;
import org.learn.dmgtakehome.tenant.Tenant;

import java.time.Instant;

public final class TenantDtos {

    private TenantDtos() {
    }

    public record CreateTenantRequest(@NotBlank String name) {
    }

    public record UpdateTenantStatusRequest(@NotNull TenantStatus status) {
    }

    public record TenantResponse(Long id, String name, TenantStatus status, Instant createdAt) {
        public static TenantResponse from(Tenant t) {
            return new TenantResponse(t.getId(), t.getName(), t.getStatus(), t.getCreatedAt());
        }
    }
}
