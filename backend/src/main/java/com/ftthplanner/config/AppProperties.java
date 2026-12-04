package com.ftthplanner.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/** Typed view of the {@code app.*} configuration block. Validated at startup. */
@Validated
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        @Valid @NotNull Cors cors,
        @Valid @NotNull Jwt jwt,
        @Valid @NotNull Auth auth,
        @Valid @NotNull Storage storage) {

    /** Failed-login throttling. */
    public record Auth(@Min(1) int maxFailedLogins, @NotNull Duration lockoutWindow) {}

    public record Cors(@NotEmpty List<String> allowedOrigins) {}

    public record Jwt(
            @NotBlank @Size(min = 32, message = "must be at least 32 characters for HS256") String secret,
            @NotNull Duration accessTokenTtl,
            @NotNull Duration refreshTokenTtl,
            @NotNull Duration refreshTokenTtlRememberMe) {}

    public record Storage(@NotBlank String photoDir) {}
}
