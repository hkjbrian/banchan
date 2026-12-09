package com.banchan.server.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Optional;

@Component
public class JwtProvider {

    private static final String ROLE_CLAIM = "role";
    private static final String STORE_ID_CLAIM = "storeId";

    private final SecretKey secretKey;
    private final Duration accessTokenTtl;
    private final Clock clock;

    public JwtProvider(AuthProperties properties, Clock clock) {
        this.secretKey = Keys.hmacShaKeyFor(properties.jwtSecret().getBytes(StandardCharsets.UTF_8));
        this.accessTokenTtl = Duration.ofMinutes(properties.accessTokenMinutes());
        this.clock = clock;
    }

    public String generateAccessToken(Long ownerId, Role role, Long storeId) {
        Instant now = clock.instant();
        return Jwts.builder()
                .subject(String.valueOf(ownerId))
                .claim(ROLE_CLAIM, role.name())
                .claim(STORE_ID_CLAIM, storeId)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTokenTtl)))
                .signWith(secretKey)
                .compact();
    }

    /** 서명·만료가 유효하고 클레임이 온전할 때만 principal을 돌려준다. */
    public Optional<OwnerPrincipal> parseAccessToken(String token) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .clock(() -> Date.from(clock.instant()))
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            Long ownerId = Long.parseLong(claims.getSubject());
            Role role = Role.valueOf(claims.get(ROLE_CLAIM, String.class));
            Object storeId = claims.get(STORE_ID_CLAIM);
            return Optional.of(new OwnerPrincipal(ownerId, role,
                    storeId == null ? null : ((Number) storeId).longValue()));
        } catch (JwtException | IllegalArgumentException | ClassCastException e) {
            return Optional.empty();
        }
    }
}
