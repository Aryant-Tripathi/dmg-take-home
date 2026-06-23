package org.learn.dmgtakehome.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.learn.dmgtakehome.common.Role;
import org.learn.dmgtakehome.user.AppUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Service
public class JwtService {

    private final SecretKey key;
    private final long ttlMinutes;

    public JwtService(@Value("${security.jwt.secret}") String secret,
                      @Value("${security.jwt.ttl-minutes}") long ttlMinutes) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.ttlMinutes = ttlMinutes;
    }

    public record IssuedToken(String token, Instant expiresAt) {}

    public IssuedToken issue(AppUser user) {
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(ttlMinutes * 60);
        var builder = Jwts.builder()
                .setSubject(user.getUsername())
                .claim("uid", user.getId())
                .claim("role", user.getRole().name())
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(exp))
                .signWith(key, SignatureAlgorithm.HS256);
        if (user.getTenantId() != null) {
            builder.claim("tid", user.getTenantId());
        }
        return new IssuedToken(builder.compact(), exp);
    }

    public AuthPrincipal parse(String token) {
        Claims claims = Jwts.parserBuilder()
                .setSigningKey(key)
                .build()
                .parseClaimsJws(token)
                .getBody();
        Long uid = claims.get("uid", Number.class).longValue();
        Number tid = claims.get("tid", Number.class);
        Role role = Role.valueOf(claims.get("role", String.class));
        return new AuthPrincipal(uid, claims.getSubject(), tid == null ? null : tid.longValue(), role);
    }
}
