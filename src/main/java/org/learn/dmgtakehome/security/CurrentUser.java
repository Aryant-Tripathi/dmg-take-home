package org.learn.dmgtakehome.security;

import org.learn.dmgtakehome.common.error.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Convenience accessor for the authenticated principal and tenant-scoping helpers. */
public final class CurrentUser {

    private CurrentUser() {
    }

    public static AuthPrincipal get() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AuthPrincipal principal)) {
            throw ApiException.forbidden("No authenticated principal");
        }
        return principal;
    }

    /**
     * Resolves the tenant a tenant-scoped operation must act on.
     * Tenant admins are pinned to their own tenant; platform admins may target any tenant
     * (falling back to the requested id).
     */
    public static Long resolveTenantId(Long requested) {
        AuthPrincipal p = get();
        if (p.isPlatformAdmin()) {
            if (requested == null) {
                throw ApiException.badRequest("tenantId is required for platform admin");
            }
            return requested;
        }
        // Tenant admin: ignore any requested override, always own tenant.
        if (requested != null && !requested.equals(p.tenantId())) {
            throw ApiException.forbidden("Cannot access another tenant's resources");
        }
        return p.tenantId();
    }

    /** Tenant id for the caller's own scope (tenant admin) or null for platform admin. */
    public static Long ownTenantId() {
        return get().tenantId();
    }
}
