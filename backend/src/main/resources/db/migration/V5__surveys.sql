-- =====================================================================
-- V5: Field surveys
--   surveys        a task: area + assignee + due date + workflow status
--   survey_points  one captured location with its observations
--   survey_photos  photo metadata (binary lives in file/object storage)
-- Workflow: ASSIGNED -> IN_PROGRESS -> SUBMITTED -> APPROVED | REJECTED
--           (REJECTED may go back to IN_PROGRESS)
-- =====================================================================

CREATE TABLE surveys (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id       uuid          NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    title            varchar(150)  NOT NULL,
    description      text,
    assigned_to      uuid          REFERENCES users (id) ON DELETE SET NULL,
    status           varchar(20)   NOT NULL DEFAULT 'ASSIGNED',
    due_date         date,
    area             geometry(Polygon, 4326),
    submitted_at     timestamptz,
    reviewed_by      uuid          REFERENCES users (id) ON DELETE SET NULL,
    reviewed_at      timestamptz,
    review_comment   text,
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          REFERENCES users (id) ON DELETE SET NULL,
    updated_by       uuid          REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_surveys_status CHECK (status IN
        ('ASSIGNED', 'IN_PROGRESS', 'SUBMITTED', 'APPROVED', 'REJECTED')),
    CONSTRAINT ck_surveys_area_valid CHECK (area IS NULL OR ST_IsValid(area))
);

CREATE INDEX ix_surveys_project_status ON surveys (project_id, status);
CREATE INDEX ix_surveys_assignee       ON surveys (assigned_to, status);
CREATE INDEX gix_surveys_area          ON surveys USING gist (area);

CREATE TRIGGER trg_surveys_updated_at
    BEFORE UPDATE ON surveys
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

-- ---------------------------------------------------------------------
-- ids may be generated on the device (UUID) so offline captures can be
-- re-sent safely: a repeated POST with the same id is an idempotent upsert.

CREATE TABLE survey_points (
    id                  uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    survey_id           uuid          NOT NULL REFERENCES surveys (id) ON DELETE CASCADE,
    geom                geometry(Point, 4326) NOT NULL,
    gps_accuracy_m      numeric(8, 2),
    captured_at         timestamptz   NOT NULL DEFAULT now(),
    pole_condition      varchar(20),
    duct_availability   varchar(20),
    obstruction         varchar(20),
    building_type       varchar(20),
    homes_count         integer,
    remarks             text,
    version             bigint        NOT NULL DEFAULT 0,
    created_at          timestamptz   NOT NULL DEFAULT now(),
    updated_at          timestamptz   NOT NULL DEFAULT now(),
    created_by          uuid          REFERENCES users (id) ON DELETE SET NULL,
    updated_by          uuid          REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_spoints_pole CHECK (pole_condition IS NULL OR pole_condition IN
        ('GOOD', 'FAIR', 'POOR', 'DAMAGED', 'NO_POLE')),
    CONSTRAINT ck_spoints_duct CHECK (duct_availability IS NULL OR duct_availability IN
        ('AVAILABLE', 'PARTIAL', 'NONE', 'UNKNOWN')),
    CONSTRAINT ck_spoints_obstruction CHECK (obstruction IS NULL OR obstruction IN
        ('NONE', 'TREE', 'ROAD_CROSSING', 'RAILWAY', 'WATERWAY', 'BUILDING', 'PERMIT_REQUIRED', 'OTHER')),
    CONSTRAINT ck_spoints_building CHECK (building_type IS NULL OR building_type IN
        ('SDU', 'MDU', 'COMMERCIAL', 'INSTITUTIONAL', 'INDUSTRIAL', 'VACANT_LOT', 'OTHER')),
    CONSTRAINT ck_spoints_homes CHECK (homes_count IS NULL OR homes_count >= 0),
    CONSTRAINT ck_spoints_accuracy CHECK (gps_accuracy_m IS NULL OR gps_accuracy_m >= 0)
);

CREATE INDEX ix_spoints_survey ON survey_points (survey_id);
CREATE INDEX gix_spoints_geom  ON survey_points USING gist (geom);

CREATE TRIGGER trg_spoints_updated_at
    BEFORE UPDATE ON survey_points
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

-- ---------------------------------------------------------------------

CREATE TABLE survey_photos (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    survey_point_id  uuid          NOT NULL REFERENCES survey_points (id) ON DELETE CASCADE,
    storage_key      varchar(500)  NOT NULL,      -- path / object key, never a URL
    file_name        varchar(255)  NOT NULL,
    content_type     varchar(100)  NOT NULL,
    size_bytes       bigint        NOT NULL,
    caption          varchar(255),
    taken_at         timestamptz,
    geom             geometry(Point, 4326),       -- from EXIF when available
    created_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT uq_sphotos_storage_key UNIQUE (storage_key),
    CONSTRAINT ck_sphotos_size CHECK (size_bytes > 0),
    CONSTRAINT ck_sphotos_type CHECK (content_type IN ('image/jpeg', 'image/png', 'image/webp', 'image/heic'))
);

CREATE INDEX ix_sphotos_point ON survey_photos (survey_point_id);
