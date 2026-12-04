package com.ftthplanner.audit;

/** Mirrors the ck_audit_action check constraint (V6). */
public enum AuditAction {
    CREATE,
    UPDATE,
    DELETE,
    IMPORT,
    EXPORT,
    STATUS_CHANGE,
    LOGIN,
    LOGIN_FAILED,
    LOGOUT,
    REGISTER
}
