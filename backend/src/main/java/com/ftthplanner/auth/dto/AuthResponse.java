package com.ftthplanner.auth.dto;

import com.ftthplanner.user.dto.UserResponse;

/**
 * @param expiresIn access token lifetime in seconds
 * @param refreshTokenExpiresAt absolute end of this session (fixed across rotations)
 */
public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresIn,
        java.time.Instant refreshTokenExpiresAt,
        UserResponse user) {}
