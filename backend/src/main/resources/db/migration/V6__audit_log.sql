-- =====================================================================
-- V6: Audit log (also feeds the dashboard "recent activity" feed)
-- Append-only. No FKs on entity_id because the referenced row may be deleted;
-- organization/user FKs use SET NULL so history survives user removal.
-- =====================================================================

CREATE TABLE audit_log (
    id               bigint       GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    organization_id  uuid         REFERENCES organizations (id) ON DELETE SET NULL,
    user_id          uuid         REFERENCES users (id) ON DELETE SET NULL,
    user_email       varchar(254),                 -- denormalised for readability
    action           varchar(30)  NOT NULL,
    entity_type      varchar(40)  NOT NULL,
    entity_id        uuid,
    project_id       uuid,                         -- no FK: keep history after project deletion
    summary          varchar(255),
    changes          jsonb,                        -- {"field": {"old": .., "new": ..}}
    ip_address       inet,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT ck_audit_action CHECK (action IN
        ('CREATE', 'UPDATE', 'DELETE', 'IMPORT', 'EXPORT', 'STATUS_CHANGE',
         'LOGIN', 'LOGIN_FAILED', 'LOGOUT', 'REGISTER'))
);

CREATE INDEX ix_audit_entity       ON audit_log (entity_type, entity_id);
CREATE INDEX ix_audit_project_time ON audit_log (project_id, created_at DESC);
CREATE INDEX ix_audit_org_time     ON audit_log (organization_id, created_at DESC);
CREATE INDEX ix_audit_user_time    ON audit_log (user_id, created_at DESC);
