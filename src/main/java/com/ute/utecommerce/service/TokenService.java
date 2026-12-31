package com.ute.utecommerce.service;

import com.ute.utecommerce.dto.Accounts.Tokens;
import com.ute.utecommerce.entity.*;
import com.ute.utecommerce.repository.*;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;
import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

@Service
public class TokenService {
    private final RefreshTokenRepository sessions;
    private final UserRepository users;
    private final UserRoleRepository grants;
    private final SecretKey key;
    private final JwtParser parser;
    private final long accessMs;
    private final long refreshMs;
    private final SecureRandom random = new SecureRandom();

    public TokenService(RefreshTokenRepository sessions, UserRepository users, UserRoleRepository grants,
                        @Value("${jwt.secret}") String secret, @Value("${jwt.expiration}") long accessMs,
                        @Value("${jwt.refresh-expiration}") long refreshMs) {
        this.sessions = sessions;
        this.users = users;
        this.grants = grants;
        this.accessMs = accessMs;
        this.refreshMs = refreshMs;
        key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        parser = Jwts.parser().verifyWith(key).requireIssuer("utecommerce").build();
    }

    static LocalDateTime now() {
        return LocalDateTime.now(ZoneOffset.UTC);
    }

    static boolean active(User user) {
        return user.getStatus() == com.ute.utecommerce.constant.UserStatus.ACTIVE && user.getEmailVerified();
    }

    private String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    Tokens issue(User user) {
        byte[] nonce = new byte[32];
        random.nextBytes(nonce);
        String raw = user.getId() + "." + Base64.getUrlEncoder().withoutPadding().encodeToString(nonce);
        RefreshToken session = new RefreshToken();
        session.setUser(user);
        session.setTokenHash(hash(raw));
        session.setExpiresAt(now().plus(Duration.ofMillis(refreshMs)));
        sessions.save(session);
        Instant issued = Instant.now();
        // A snapshot for UI routing. resume() always authorizes against current database grants.
        var roles = new TreeSet<String>();
        grants.findByUser_Id(user.getId()).forEach(grant -> roles.add(grant.getRole().getName()));
        String jwt = Jwts.builder().issuer("utecommerce").subject(user.getId().toString()).claim("roles", roles)
                .id(session.getId().toString()).issuedAt(Date.from(issued))
                .expiration(Date.from(issued.plusMillis(accessMs))).signWith(key).compact();
        return new Tokens(jwt, raw, accessMs / 1000, roles);
    }

    @Transactional
    public Tokens rotate(String raw) {
        // Lock the account first, as in password changes and administrative revocation.
        long id;
        try {
            id = Long.parseLong(raw.split("[.]", 2)[0]);
        } catch (NumberFormatException ex) {
            throw new ResponseStatusException(UNAUTHORIZED);
        }
        User user = users.findLockedById(id).filter(TokenService::active)
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
        RefreshToken old = sessions.findByTokenHashAndRevokedAtIsNullAndExpiresAtGreaterThan(hash(raw), now())
                .filter(s -> s.getUser().getId().equals(id))
                .orElseThrow(() -> new ResponseStatusException(UNAUTHORIZED));
        old.setRevokedAt(now());
        return issue(user);
    }

    void revokeAll(Long id) {
        sessions.findByUser_IdAndRevokedAtIsNull(id).forEach(s -> s.setRevokedAt(now()));
    }

    @Transactional(readOnly=true)
    public Authentication authenticate(String jwt) {
        return resume(verify(jwt));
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

    @Transactional(readOnly=true)
    public Authentication resume(SessionRef ref) {
        if (ref == null || !ref.expiresAt().isAfter(Instant.now())) return null;
        RefreshToken session = sessions.findById(ref.id()).orElse(null);
        if (session == null || session.getRevokedAt() != null || !session.getExpiresAt().isAfter(now())) return null;
        User user = session.getUser();
        if (!user.getId().toString().equals(ref.subject()) || !active(user)) return null;
        var roles = grants.findByUser_Id(user.getId()).stream()
                .map(g -> new SimpleGrantedAuthority("ROLE_" + g.getRole().getName())).toList();
        return UsernamePasswordAuthenticationToken.authenticated(user.getId(), null, roles);
    }
}
