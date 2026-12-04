package com.ftthplanner.user.dto;

import com.ftthplanner.user.RoleName;
import jakarta.validation.constraints.Size;
import java.util.Set;

/** Partial update: null fields are left unchanged. */
public record UpdateUserRequest(
        Boolean enabled,
        @Size(min = 1, message = "a user needs at least one role") Set<RoleName> roles) {}
