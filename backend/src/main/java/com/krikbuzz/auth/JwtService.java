package com.krikbuzz.auth;

import com.krikbuzz.common.AppProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtService {
    private static final String DEV_PLACEHOLDER = "dev-only-insecure-secret-change-in-production-min-32-bytes!";
    private final SecretKey secretKey;
    private final long expiryMinutes;

    public JwtService(AppProperties properties, Environment env) {
        String rawSecret = properties.jwt().secret();
        if (rawSecret == null || rawSecret.getBytes(StandardCharsets.UTF_8).length < 32) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 bytes long");
        }
        if (env.acceptsProfiles(Profiles.of("prod"))
                && (DEV_PLACEHOLDER.equals(rawSecret) || rawSecret.startsWith("replace_with"))) {
            throw new IllegalStateException("Insecure placeholder JWT_SECRET rejected in prod profile!");
        }
        this.secretKey = Keys.hmacShaKeyFor(rawSecret.getBytes(StandardCharsets.UTF_8));
        this.expiryMinutes = Math.max(properties.jwt().expiryMinutes(), 5L);
    }

    public String issueToken(UserEntity user) {
        Instant now = Instant.now();
        Instant exp = now.plus(expiryMinutes, ChronoUnit.MINUTES);
        return Jwts.builder()
                .subject(String.valueOf(user.getId()))
                .claim("email", user.getEmail())
                .claim("name", user.getName())
                .claim("role", user.getRole().name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(exp))
                .signWith(secretKey)
                .compact();
    }

    public UserPrincipal parseToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long userId = Long.parseLong(claims.getSubject());
            String email = claims.get("email", String.class);
            String name = claims.get("name", String.class);
            String roleStr = claims.get("role", String.class);
            Role role = Role.valueOf(roleStr);
            return new UserPrincipal(userId, email, name, role);
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }
}
