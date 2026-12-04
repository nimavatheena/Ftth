package com.ftthplanner.user.dto;

import com.ftthplanner.user.RoleName;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String fullName,
        String email,
        UUID organizationId,
        String organizationName,
        Set<RoleName> roles,
        boolean enabled,
        Instant lastLoginAt,
        Instant createdAt) {}
