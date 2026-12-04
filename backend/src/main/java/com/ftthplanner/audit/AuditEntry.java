package com.ftthplanner.audit;

import java.util.UUID;

/** One audit_log row. Nullable fields may be left null. */
public record AuditEntry(
        AuditAction action,
        String entityType,
        UUID entityId,
        UUID organizationId,
        UUID userId,
        String userEmail,
        UUID projectId,
        String summary,
        String ipAddress) {}
