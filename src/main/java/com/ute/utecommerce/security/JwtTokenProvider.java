package com.ute.utecommerce.security;

import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.Set;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class JwtTokenProvider {
    private static final String ISSUER = "utecommerce";
    private final SecretKey key;
    private final JwtParser parser;
    private final long accessMs;

    public JwtTokenProvider(@Value("${jwt.secret}") String secret, @Value("${jwt.expiration}") long accessMs) {
        this.accessMs = accessMs;
        key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        parser = Jwts.parser().verifyWith(key).requireIssuer(ISSUER).build();
    }

    public long lifetimeSeconds() {
        return accessMs / 1000;
    }

    public String issue(long userId, long sessionId, Set<String> roles) {
        Instant issued = Instant.now();
        return Jwts.builder().issuer(ISSUER).subject(Long.toString(userId)).claim("roles", roles)
                .id(Long.toString(sessionId)).issuedAt(Date.from(issued))
                .expiration(Date.from(issued.plusMillis(accessMs))).signWith(key).compact();
    }

    // Keep only verified claims on the socket, never the bearer token itself.
    public record SessionRef(long id, String subject, Instant expiresAt) {}

    public SessionRef verify(String jwt) {
        try {
            Claims claims = parser.parseSignedClaims(jwt).getPayload();
            if (claims.getExpiration() == null) return null;
            return new SessionRef(Long.parseLong(claims.getId()), claims.getSubject(), claims.getExpiration().toInstant());
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }
}
