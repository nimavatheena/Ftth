package com.ftthplanner.user;

/** Matches rows seeded in the {@code roles} table (V2). */
public enum RoleName {
    ADMIN,
    PLANNER,
    SURVEYOR,
    VIEWER;

    /** Spring Security authority, e.g. {@code ROLE_ADMIN}, for {@code hasRole('ADMIN')}. */
    public String authority() {
        return "ROLE_" + name();
    }
}
