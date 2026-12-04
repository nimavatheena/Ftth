package com.ftthplanner.audit;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuditService {

    private static final String INSERT = """
            INSERT INTO audit_log (action, entity_type, entity_id, organization_id, user_id, user_email,
                                   project_id, summary, ip_address)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS inet))
            """;

    private final JdbcTemplate jdbc;

    public AuditService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Writes in the caller's transaction: the entry is only kept if the audited change commits. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void record(AuditEntry e) {
        insert(e);
    }

    /**
     * Writes in its own transaction, so the entry survives even when the caller fails
     * (e.g. LOGIN_FAILED, where the request ends with an exception).
     * Must not reference rows the caller hasn't committed yet.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordIndependently(AuditEntry e) {
        insert(e);
    }

    private void insert(AuditEntry e) {
        jdbc.update(INSERT,
                e.action().name(), e.entityType(), e.entityId(), e.organizationId(), e.userId(),
                e.userEmail(), e.projectId(), truncate(e.summary()), e.ipAddress());
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 255 ? s : s.substring(0, 255);
    }
}
