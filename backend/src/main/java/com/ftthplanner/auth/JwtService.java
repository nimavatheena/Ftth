package com.ftthplanner.auth;

import com.ftthplanner.config.AppProperties;
import com.ftthplanner.user.RoleName;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/** Issues and verifies short-lived HS256 access tokens. Refresh tokens are opaque (see AuthService). */
@Service
public class JwtService {

    static final String ISSUER = "ftth-planner";
    private static final String CLAIM_EMAIL = "email";
    private static final String CLAIM_ORG = "org";
    private static final String CLAIM_ROLES = "roles";

    private final SecretKey key;
    private final Duration accessTtl;
    private final Clock clock;

    @Autowired
    public JwtService(AppProperties props) {
        this(props, Clock.systemUTC());
    }

    JwtService(AppProperties props, Clock clock) {
        this.key = Keys.hmacShaKeyFor(props.jwt().secret().getBytes(StandardCharsets.UTF_8));
        this.accessTtl = props.jwt().accessTokenTtl();
        this.clock = clock;
    }

    public String createAccessToken(AuthUser user) {
        Instant now = clock.instant();
        return Jwts.builder()
                .issuer(ISSUER)
                .subject(user.id().toString())
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessTtl)))
                .claim(CLAIM_EMAIL, user.email())
                .claim(CLAIM_ORG, user.organizationId().toString())
                .claim(CLAIM_ROLES, user.roles().stream().map(Enum::name).toList())
                .signWith(key)
                .compact();
    }

    /** @throws JwtException if the token is malformed, tampered with, expired or not ours. */
    public AuthUser parse(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(ISSUER)
                .clock(() -> Date.from(clock.instant()))
                .clockSkewSeconds(30)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        try {
            return new AuthUser(
                    UUID.fromString(claims.getSubject()),
                    claims.get(CLAIM_EMAIL, String.class),
                    UUID.fromString(claims.get(CLAIM_ORG, String.class)),
                    parseRoles(claims.get(CLAIM_ROLES, List.class)));
        } catch (RuntimeException e) {
            throw new JwtException("Malformed token claims", e);
        }
    }

    public long accessTokenTtlSeconds() {
        return accessTtl.toSeconds();
    }

    private static Set<RoleName> parseRoles(List<?> raw) {
        Set<RoleName> roles = EnumSet.noneOf(RoleName.class);
        if (raw != null) {
            raw.forEach(r -> roles.add(RoleName.valueOf(String.valueOf(r))));
        }
        return roles;
    }
}
