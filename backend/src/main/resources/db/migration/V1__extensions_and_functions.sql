-- =====================================================================
-- V1: Extensions and shared trigger functions
-- =====================================================================
-- Storage SRID is 4326 (WGS84 lon/lat) everywhere.
-- Lengths/areas are computed on the spheroid via the geography type, which
-- is accurate worldwide without having to pick a UTM zone. (EPSG:3857 is NOT
-- used for measurement: its scale error grows with latitude, ~+41% at 45°.)
-- =====================================================================

CREATE EXTENSION IF NOT EXISTS postgis;

-- Keeps updated_at current on every UPDATE.
CREATE OR REPLACE FUNCTION fn_set_updated_at()
RETURNS trigger
LANGUAGE plpgsql AS
$$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

-- Computes length_m (metres, geodesic) for LINESTRING tables.
CREATE OR REPLACE FUNCTION fn_set_length_m()
RETURNS trigger
LANGUAGE plpgsql AS
$$
BEGIN
    IF NEW.geom IS NULL THEN
        NEW.length_m := NULL;
    ELSE
        NEW.length_m := round(ST_Length(NEW.geom::geography)::numeric, 2);
    END IF;
    RETURN NEW;
END;
$$;

-- Computes area_m2 (square metres, geodesic) for POLYGON tables.
CREATE OR REPLACE FUNCTION fn_set_area_m2()
RETURNS trigger
LANGUAGE plpgsql AS
$$
BEGIN
    IF NEW.geom IS NULL THEN
        NEW.area_m2 := NULL;
    ELSE
        NEW.area_m2 := round(ST_Area(NEW.geom::geography)::numeric, 2);
    END IF;
    RETURN NEW;
END;
$$;
