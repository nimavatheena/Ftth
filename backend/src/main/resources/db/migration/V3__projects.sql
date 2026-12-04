-- =====================================================================
-- V3: Projects
-- =====================================================================

CREATE TABLE projects (
    id               uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    organization_id  uuid         NOT NULL REFERENCES organizations (id) ON DELETE RESTRICT,
    code             varchar(30),
    name             varchar(150) NOT NULL,
    area_name        varchar(150),                          -- area / city
    description      text,
    status           varchar(20)  NOT NULL DEFAULT 'PLANNING',
    owner_id         uuid         REFERENCES users (id) ON DELETE SET NULL,
    -- Optional user-drawn project boundary (used for the dashboard mini-map;
    -- when NULL the extent is derived from the project's features).
    boundary         geometry(Polygon, 4326),
    version          bigint       NOT NULL DEFAULT 0,       -- optimistic locking
    created_at       timestamptz  NOT NULL DEFAULT now(),
    updated_at       timestamptz  NOT NULL DEFAULT now(),
    created_by       uuid         REFERENCES users (id) ON DELETE SET NULL,
    updated_by       uuid         REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT uq_projects_org_name UNIQUE (organization_id, name),
    CONSTRAINT ck_projects_status CHECK (status IN
        ('PLANNING', 'DESIGN', 'IN_PROGRESS', 'ON_HOLD', 'COMPLETED', 'ARCHIVED')),
    CONSTRAINT ck_projects_boundary_valid CHECK (boundary IS NULL OR ST_IsValid(boundary))
);

CREATE INDEX ix_projects_organization ON projects (organization_id);
CREATE INDEX ix_projects_owner        ON projects (owner_id);
CREATE INDEX ix_projects_updated_at   ON projects (updated_at DESC);
CREATE INDEX gix_projects_boundary    ON projects USING gist (boundary);

CREATE TRIGGER trg_projects_updated_at
    BEFORE UPDATE ON projects
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();
