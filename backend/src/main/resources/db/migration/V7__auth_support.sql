-- =====================================================================
-- V7: Auth support
-- =====================================================================

-- Organization names are unique regardless of case ("Acme" == "ACME"),
-- because registering into an existing organization requires admin approval.
ALTER TABLE organizations DROP CONSTRAINT uq_organizations_name;
CREATE UNIQUE INDEX uq_organizations_name_ci ON organizations (lower(name));

-- Failed-login throttling counts recent LOGIN_FAILED rows per email.
CREATE INDEX ix_audit_email_action_time ON audit_log (user_email, action, created_at DESC);

-- Nightly purge of expired refresh tokens.
CREATE INDEX ix_refresh_tokens_expires ON refresh_tokens (expires_at);
