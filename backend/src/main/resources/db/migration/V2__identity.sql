-- =====================================================================
-- V2: Organizations, users, roles, refresh tokens
-- =====================================================================

CREATE TABLE organizations (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    name        varchar(150) NOT NULL,
    created_at  timestamptz  NOT NULL DEFAULT now(),
    updated_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_organizations_name UNIQUE (name)
);

CREATE TRIGGER trg_organizations_updated_at
    BEFORE UPDATE ON organizations
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

-- ---------------------------------------------------------------------

CREATE TABLE roles (
    id    smallint    PRIMARY KEY,
    name  varchar(30) NOT NULL,
    CONSTRAINT uq_roles_name UNIQUE (name)
);

INSERT INTO roles (id, name) VALUES
    (1, 'ADMIN'),
    (2, 'PLANNER'),
    (3, 'SURVEYOR'),
    (4, 'VIEWER');

-- ---------------------------------------------------------------------

CREATE TABLE users (
    id               uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  uuid         NOT NULL REFERENCES organizations (id) ON DELETE RESTRICT,
    full_name        varchar(120) NOT NULL,
    -- Always stored lower-case so a plain unique constraint is case-insensitive.
    email            varchar(254) NOT NULL,
    password_hash    varchar(100) NOT NULL,            -- BCrypt
    enabled          boolean      NOT NULL DEFAULT true,
    last_login_at    timestamptz,
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       uuid,
    updated_by       uuid,
    CONSTRAINT uq_users_email UNIQUE (email),
    CONSTRAINT ck_users_email_lower CHECK (email = lower(email))
);

-- Self-references added after the table exists.
ALTER TABLE users
    ADD CONSTRAINT fk_users_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_users_updated_by FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE SET NULL;

CREATE INDEX ix_users_organization ON users (organization_id);

CREATE TRIGGER trg_users_updated_at
    BEFORE UPDATE ON users
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

-- ---------------------------------------------------------------------

CREATE TABLE user_roles (
    user_id  uuid     NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    role_id  smallint NOT NULL REFERENCES roles (id) ON DELETE RESTRICT,
    PRIMARY KEY (user_id, role_id)
);

CREATE INDEX ix_user_roles_role ON user_roles (role_id);

-- ---------------------------------------------------------------------
-- Refresh tokens are stored hashed (SHA-256) so a DB leak can't be replayed.
-- Rotation: each refresh revokes the old row and links the replacement.

CREATE TABLE refresh_tokens (
    id           uuid        PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      uuid        NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash   varchar(64) NOT NULL,
    expires_at   timestamptz NOT NULL,
    revoked_at   timestamptz,
    replaced_by  uuid        REFERENCES refresh_tokens (id) ON DELETE SET NULL,
    user_agent   varchar(255),
    created_at   timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash)
);

CREATE INDEX ix_refresh_tokens_user ON refresh_tokens (user_id);
