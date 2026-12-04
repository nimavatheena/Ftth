package com.ftthplanner.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ftthplanner.config.AppProperties;
import com.ftthplanner.user.RoleName;
import io.jsonwebtoken.JwtException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private static final Instant NOW = Instant.parse("2026-01-01T12:00:00Z");
    private static final AuthUser USER = new AuthUser(UUID.randomUUID(), "planner@example.com", UUID.randomUUID(),
            EnumSet.of(RoleName.PLANNER, RoleName.SURVEYOR));

    private static AppProperties props(String secret) {
        return new AppProperties(
                new AppProperties.Cors(List.of("http://localhost:4200")),
                new AppProperties.Jwt(secret, Duration.ofMinutes(15), Duration.ofDays(7), Duration.ofDays(30)),
                new AppProperties.Auth(5, Duration.ofMinutes(15)),
                new AppProperties.Storage("./data"));
    }

    private static JwtService at(Instant instant, String secret) {
        return new JwtService(props(secret), Clock.fixed(instant, ZoneOffset.UTC));
    }

    private static final String SECRET = "test-secret-test-secret-test-secret-123";

    @Test
    void roundTripPreservesClaims() {
        String token = at(NOW, SECRET).createAccessToken(USER);
        assertThat(at(NOW.plusSeconds(60), SECRET).parse(token)).isEqualTo(USER);
    }

    @Test
    void expiredTokenIsRejected() {
        String token = at(NOW, SECRET).createAccessToken(USER);
        // 15 min TTL + 30 s allowed clock skew
        assertThatThrownBy(() -> at(NOW.plus(Duration.ofMinutes(16)), SECRET).parse(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void tokenSignedWithAnotherSecretIsRejected() {
        String token = at(NOW, "another-secret-another-secret-another-1").createAccessToken(USER);
        assertThatThrownBy(() -> at(NOW, SECRET).parse(token)).isInstanceOf(JwtException.class);
    }

    @Test
    void tamperedPayloadIsRejected() {
        String token = at(NOW, SECRET).createAccessToken(USER);
        String[] parts = token.split("\\.");
        String forgedPayload = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(
                ("{\"iss\":\"ftth-planner\",\"sub\":\"" + USER.id() + "\",\"roles\":[\"ADMIN\"]}").getBytes());
        String forged = parts[0] + "." + forgedPayload + "." + parts[2];
        assertThatThrownBy(() -> at(NOW, SECRET).parse(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void garbageIsRejected() {
        assertThatThrownBy(() -> at(NOW, SECRET).parse("not-a-jwt")).isInstanceOf(JwtException.class);
    }
}
