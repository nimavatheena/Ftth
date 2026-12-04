package com.ftthplanner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** Applies all Flyway migrations to a real PostGIS container and checks the schema behaves. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class SchemaMigrationIT {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MockMvc mvc;

    UUID projectId;

    @BeforeEach
    void createProject() {
        UUID orgId = jdbc.queryForObject(
                "INSERT INTO organizations (name) VALUES (?) RETURNING id", UUID.class, "Org " + UUID.randomUUID());
        projectId = jdbc.queryForObject(
                "INSERT INTO projects (organization_id, name) VALUES (?, 'Test') RETURNING id", UUID.class, orgId);
    }

    @Test
    void allTablesExist() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'", String.class);
        assertThat(tables).contains(
                "organizations", "roles", "users", "user_roles", "refresh_tokens", "projects",
                "network_assets", "cables", "ducts", "cable_ducts", "zones",
                "surveys", "survey_points", "survey_photos", "audit_log");
    }

    @Test
    void rolesAreSeeded() {
        assertThat(jdbc.queryForList("SELECT name FROM roles ORDER BY id", String.class))
                .containsExactly("ADMIN", "PLANNER", "SURVEYOR", "VIEWER");
    }

    @Test
    void everyGeometryColumnHasAGistIndex() {
        List<String> missing = jdbc.queryForList("""
                SELECT c.f_table_name || '.' || c.f_geometry_column
                FROM geometry_columns c
                WHERE c.f_table_schema = 'public'
                  AND NOT EXISTS (
                      SELECT 1 FROM pg_indexes i
                      WHERE i.tablename = c.f_table_name
                        AND i.indexdef ILIKE '%USING gist%(' || c.f_geometry_column || ')%')
                """, String.class);
        assertThat(missing).as("geometry columns without a GiST index").isEmpty();
    }

    @Test
    void geometryColumnsUseSrid4326() {
        List<Integer> srids = jdbc.queryForList(
                "SELECT DISTINCT srid FROM geometry_columns WHERE f_table_schema = 'public'", Integer.class);
        assertThat(srids).containsExactly(4326);
    }

    @Test
    void cableLengthIsComputedGeodesically() {
        // 0.001° of longitude along the equator ≈ 111.32 m on WGS84.
        BigDecimal length = jdbc.queryForObject("""
                INSERT INTO cables (project_id, cable_type, geom)
                VALUES (?, 'FEEDER', ST_GeomFromText('LINESTRING(0 0, 0.001 0)', 4326))
                RETURNING length_m
                """, BigDecimal.class, projectId);
        assertThat(length.doubleValue()).isBetween(111.0, 111.6);
    }

    @Test
    void cableLengthIsRecomputedWhenGeometryChanges() {
        UUID id = jdbc.queryForObject("""
                INSERT INTO cables (project_id, cable_type, geom)
                VALUES (?, 'DROP', ST_GeomFromText('LINESTRING(0 0, 0.001 0)', 4326)) RETURNING id
                """, UUID.class, projectId);
        BigDecimal length = jdbc.queryForObject("""
                UPDATE cables SET geom = ST_GeomFromText('LINESTRING(0 0, 0.002 0)', 4326)
                WHERE id = ? RETURNING length_m
                """, BigDecimal.class, id);
        assertThat(length.doubleValue()).isBetween(222.2, 223.0);
    }

    @Test
    void zoneAreaIsComputedGeodesically() {
        // 0.001° x 0.001° square at the equator ≈ 111.32 m x 110.57 m ≈ 12 309 m².
        BigDecimal area = jdbc.queryForObject("""
                INSERT INTO zones (project_id, zone_type, geom)
                VALUES (?, 'SERVICE_AREA',
                        ST_GeomFromText('POLYGON((0 0, 0.001 0, 0.001 0.001, 0 0.001, 0 0))', 4326))
                RETURNING area_m2
                """, BigDecimal.class, projectId);
        assertThat(area.doubleValue()).isBetween(12_200.0, 12_400.0);
    }

    @Test
    void splitterRatioIsOnlyAllowedOnSplitters() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO network_assets (project_id, asset_type, splitter_ratio, geom)
                VALUES (?, 'POLE', '1:8', ST_SetSRID(ST_MakePoint(0, 0), 4326))
                """, projectId))
                .isInstanceOf(DataIntegrityViolationException.class);

        int ok = jdbc.update("""
                INSERT INTO network_assets (project_id, asset_type, splitter_ratio, geom)
                VALUES (?, 'SPLITTER', '1:8', ST_SetSRID(ST_MakePoint(0, 0), 4326))
                """, projectId);
        assertThat(ok).isEqualTo(1);
    }

    @Test
    void geometryWithWrongSridIsRejected() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO network_assets (project_id, asset_type, geom)
                VALUES (?, 'POLE', ST_SetSRID(ST_MakePoint(0, 0), 3857))
                """, projectId))
                .isInstanceOf(DataAccessException.class)
                .hasMessageContaining("SRID");
    }

    @Test
    void userEmailMustBeLowerCase() {
        UUID orgId = jdbc.queryForObject(
                "SELECT organization_id FROM projects WHERE id = ?", UUID.class, projectId);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO users (organization_id, full_name, email, password_hash)
                VALUES (?, 'A', 'Mixed@Case.com', 'x')
                """, orgId))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void bboxQueryUsesSpatialFilter() {
        jdbc.update("""
                INSERT INTO network_assets (project_id, asset_type, geom) VALUES
                  (?, 'POLE', ST_SetSRID(ST_MakePoint(8.55, 47.37), 4326)),
                  (?, 'POLE', ST_SetSRID(ST_MakePoint(9.50, 47.37), 4326))
                """, projectId, projectId);
        Integer inside = jdbc.queryForObject("""
                SELECT count(*) FROM network_assets
                WHERE project_id = ? AND geom && ST_MakeEnvelope(8.5, 47.3, 8.6, 47.4, 4326)
                """, Integer.class, projectId);
        assertThat(inside).isEqualTo(1);
    }

    @Test
    void systemInfoReportsPostgisAndLatestMigration() throws Exception {
        mvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postgisVersion").isNotEmpty())
                .andExpect(jsonPath("$.schemaVersion").value("8"));
    }
}
