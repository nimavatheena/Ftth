package com.ftthplanner.auth.dto;

/**
 * @param status  ACTIVE (new organization, signed in) or PENDING_APPROVAL (joined an existing one)
 * @param session tokens when ACTIVE, otherwise null
 */
public record RegisterResponse(Status status, String message, AuthResponse session) {

    public enum Status {
        ACTIVE,
        PENDING_APPROVAL
    }

    public static RegisterResponse active(AuthResponse session) {
        return new RegisterResponse(Status.ACTIVE, "Account created. You are the administrator of this organization.",
                session);
    }

    public static RegisterResponse pending(String organization) {
        return new RegisterResponse(Status.PENDING_APPROVAL,
                "Account created. An administrator of " + organization + " must approve it before you can sign in.",
                null);
    }
}
