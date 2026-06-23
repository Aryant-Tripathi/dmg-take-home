package org.learn.dmgtakehome.security.dto;

import org.learn.dmgtakehome.common.Role;

import java.time.Instant;

public record LoginResponse(
        String token,
        Role role,
        Long tenantId,
        Instant expiresAt
) {
}
