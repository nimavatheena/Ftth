-- =====================================================================
-- V4: Network features
--   network_assets  POINT       OLT, FDT, FAT(FDB), splitter, closure, ...
--   cables          LINESTRING  feeder / distribution / drop
--   ducts           LINESTRING  duct / trench / microduct / conduit
--   zones           POLYGON     service area, FDT/FAT coverage, survey area
-- All lifecycle status values are shared: PLANNED -> UNDER_CONSTRUCTION -> BUILT
-- =====================================================================

CREATE TABLE network_assets (
    id               uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id       uuid          NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    asset_type       varchar(20)   NOT NULL,
    code             varchar(50),
    name             varchar(150),
    status           varchar(20)   NOT NULL DEFAULT 'PLANNED',
    capacity         integer,                     -- ports / fibres / slots
    splitter_ratio   varchar(6),                  -- e.g. 1:8 (SPLITTER only)
    -- Physical containment: a splitter inside an FDT, a closure in a handhole...
    parent_asset_id  uuid          REFERENCES network_assets (id) ON DELETE SET NULL,
    homes_count      integer,                     -- CUSTOMER: units at this address
    address          varchar(255),
    properties       jsonb         NOT NULL DEFAULT '{}'::jsonb,
    notes            text,
    geom             geometry(Point, 4326) NOT NULL,
    version          bigint        NOT NULL DEFAULT 0,
    created_at       timestamptz   NOT NULL DEFAULT now(),
    updated_at       timestamptz   NOT NULL DEFAULT now(),
    created_by       uuid          REFERENCES users (id) ON DELETE SET NULL,
    updated_by       uuid          REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_assets_type CHECK (asset_type IN
        ('OLT', 'FDT', 'FAT', 'SPLITTER', 'SPLICE_CLOSURE', 'HANDHOLE', 'POLE', 'CUSTOMER')),
    CONSTRAINT ck_assets_status CHECK (status IN ('PLANNED', 'UNDER_CONSTRUCTION', 'BUILT')),
    CONSTRAINT ck_assets_capacity CHECK (capacity IS NULL OR capacity > 0),
    CONSTRAINT ck_assets_homes CHECK (homes_count IS NULL OR homes_count >= 0),
    CONSTRAINT ck_assets_splitter_ratio CHECK (
        splitter_ratio IS NULL
        OR (asset_type = 'SPLITTER' AND splitter_ratio IN ('1:2', '1:4', '1:8', '1:16', '1:32', '1:64', '1:128'))),
    CONSTRAINT ck_assets_not_own_parent CHECK (parent_asset_id IS NULL OR parent_asset_id <> id)
);

CREATE INDEX ix_assets_project_type ON network_assets (project_id, asset_type);
CREATE INDEX ix_assets_parent       ON network_assets (parent_asset_id);
CREATE INDEX gix_assets_geom        ON network_assets USING gist (geom);

CREATE TRIGGER trg_assets_updated_at
    BEFORE UPDATE ON network_assets
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

-- ---------------------------------------------------------------------

CREATE TABLE cables (
    id                uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id        uuid          NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    cable_type        varchar(20)   NOT NULL,
    code              varchar(50),
    name              varchar(150),
    status            varchar(20)   NOT NULL DEFAULT 'PLANNED',
    core_count        integer,
    fiber_type        varchar(20)   NOT NULL DEFAULT 'G.652D',
    installation      varchar(20),
    -- Connectivity (phase 2): the nodes this cable runs between.
    from_asset_id     uuid          REFERENCES network_assets (id) ON DELETE SET NULL,
    to_asset_id       uuid          REFERENCES network_assets (id) ON DELETE SET NULL,
    slack_m           numeric(10, 2) NOT NULL DEFAULT 0,   -- service loops etc.
    length_m          numeric(12, 2),                      -- set by trigger
    properties        jsonb         NOT NULL DEFAULT '{}'::jsonb,
    notes             text,
    geom              geometry(LineString, 4326) NOT NULL,
    version           bigint        NOT NULL DEFAULT 0,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    created_by        uuid          REFERENCES users (id) ON DELETE SET NULL,
    updated_by        uuid          REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_cables_type CHECK (cable_type IN ('FEEDER', 'DISTRIBUTION', 'DROP')),
    CONSTRAINT ck_cables_status CHECK (status IN ('PLANNED', 'UNDER_CONSTRUCTION', 'BUILT')),
    CONSTRAINT ck_cables_cores CHECK (core_count IS NULL OR core_count > 0),
    CONSTRAINT ck_cables_installation CHECK (installation IS NULL OR installation IN
        ('AERIAL', 'UNDERGROUND', 'DUCT', 'DIRECT_BURIED', 'FACADE')),
    CONSTRAINT ck_cables_slack CHECK (slack_m >= 0),
    CONSTRAINT ck_cables_geom_valid CHECK (ST_NPoints(geom) >= 2)
);

CREATE INDEX ix_cables_project_type ON cables (project_id, cable_type);
CREATE INDEX ix_cables_from_asset   ON cables (from_asset_id);
CREATE INDEX ix_cables_to_asset     ON cables (to_asset_id);
CREATE INDEX gix_cables_geom        ON cables USING gist (geom);

CREATE TRIGGER trg_cables_updated_at
    BEFORE UPDATE ON cables
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

CREATE TRIGGER trg_cables_length
    BEFORE INSERT OR UPDATE OF geom ON cables
    FOR EACH ROW EXECUTE FUNCTION fn_set_length_m();

-- ---------------------------------------------------------------------

CREATE TABLE ducts (
    id                uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id        uuid          NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    duct_type         varchar(20)   NOT NULL,
    code              varchar(50),
    name              varchar(150),
    status            varchar(20)   NOT NULL DEFAULT 'PLANNED',
    diameter_mm       integer,
    sub_duct_count    integer,
    material          varchar(30),
    depth_m           numeric(5, 2),
    from_asset_id     uuid          REFERENCES network_assets (id) ON DELETE SET NULL,
    to_asset_id       uuid          REFERENCES network_assets (id) ON DELETE SET NULL,
    length_m          numeric(12, 2),                      -- set by trigger
    properties        jsonb         NOT NULL DEFAULT '{}'::jsonb,
    notes             text,
    geom              geometry(LineString, 4326) NOT NULL,
    version           bigint        NOT NULL DEFAULT 0,
    created_at        timestamptz   NOT NULL DEFAULT now(),
    updated_at        timestamptz   NOT NULL DEFAULT now(),
    created_by        uuid          REFERENCES users (id) ON DELETE SET NULL,
    updated_by        uuid          REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_ducts_type CHECK (duct_type IN ('DUCT', 'TRENCH', 'MICRODUCT', 'CONDUIT')),
    CONSTRAINT ck_ducts_status CHECK (status IN ('PLANNED', 'UNDER_CONSTRUCTION', 'BUILT')),
    CONSTRAINT ck_ducts_diameter CHECK (diameter_mm IS NULL OR diameter_mm > 0),
    CONSTRAINT ck_ducts_subducts CHECK (sub_duct_count IS NULL OR sub_duct_count >= 0),
    CONSTRAINT ck_ducts_depth CHECK (depth_m IS NULL OR depth_m >= 0),
    CONSTRAINT ck_ducts_geom_valid CHECK (ST_NPoints(geom) >= 2)
);

CREATE INDEX ix_ducts_project ON ducts (project_id);
CREATE INDEX gix_ducts_geom   ON ducts USING gist (geom);

CREATE TRIGGER trg_ducts_updated_at
    BEFORE UPDATE ON ducts
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

CREATE TRIGGER trg_ducts_length
    BEFORE INSERT OR UPDATE OF geom ON ducts
    FOR EACH ROW EXECUTE FUNCTION fn_set_length_m();

-- Which cables run through which ducts (phase 2 routing).
CREATE TABLE cable_ducts (
    cable_id  uuid NOT NULL REFERENCES cables (id) ON DELETE CASCADE,
    duct_id   uuid NOT NULL REFERENCES ducts (id) ON DELETE CASCADE,
    PRIMARY KEY (cable_id, duct_id)
);

CREATE INDEX ix_cable_ducts_duct ON cable_ducts (duct_id);

-- ---------------------------------------------------------------------

CREATE TABLE zones (
    id                 uuid          PRIMARY KEY DEFAULT gen_random_uuid(),
    project_id         uuid          NOT NULL REFERENCES projects (id) ON DELETE CASCADE,
    zone_type          varchar(20)   NOT NULL,
    code               varchar(50),
    name               varchar(150),
    status             varchar(20)   NOT NULL DEFAULT 'PLANNED',
    -- FDT / FAT that serves this coverage zone.
    serving_asset_id   uuid          REFERENCES network_assets (id) ON DELETE SET NULL,
    homes_passed       integer,                            -- cached count (phase 2)
    area_m2            numeric(14, 2),                     -- set by trigger
    properties         jsonb         NOT NULL DEFAULT '{}'::jsonb,
    notes              text,
    geom               geometry(Polygon, 4326) NOT NULL,
    version            bigint        NOT NULL DEFAULT 0,
    created_at         timestamptz   NOT NULL DEFAULT now(),
    updated_at         timestamptz   NOT NULL DEFAULT now(),
    created_by         uuid          REFERENCES users (id) ON DELETE SET NULL,
    updated_by         uuid          REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_zones_type CHECK (zone_type IN ('SERVICE_AREA', 'FDT_ZONE', 'FAT_ZONE', 'SURVEY_AREA')),
    CONSTRAINT ck_zones_status CHECK (status IN ('PLANNED', 'UNDER_CONSTRUCTION', 'BUILT')),
    CONSTRAINT ck_zones_homes CHECK (homes_passed IS NULL OR homes_passed >= 0),
    CONSTRAINT ck_zones_geom_valid CHECK (ST_IsValid(geom))
);

CREATE INDEX ix_zones_project_type ON zones (project_id, zone_type);
CREATE INDEX ix_zones_serving      ON zones (serving_asset_id);
CREATE INDEX gix_zones_geom        ON zones USING gist (geom);

CREATE TRIGGER trg_zones_updated_at
    BEFORE UPDATE ON zones
    FOR EACH ROW EXECUTE FUNCTION fn_set_updated_at();

CREATE TRIGGER trg_zones_area
    BEFORE INSERT OR UPDATE OF geom ON zones
    FOR EACH ROW EXECUTE FUNCTION fn_set_area_m2();
