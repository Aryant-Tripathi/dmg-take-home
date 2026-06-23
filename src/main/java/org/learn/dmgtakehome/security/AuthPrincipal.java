package org.learn.dmgtakehome.security;

import org.learn.dmgtakehome.common.Role;

/** Authenticated principal extracted from the JWT and stored in the SecurityContext. */
public record AuthPrincipal(Long userId, String username, Long tenantId, Role role) {

    public boolean isPlatformAdmin() {
        return role == Role.PLATFORM_ADMIN;
    }
}
