package com.ftthplanner.dashboard;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.support.ApiIntegrationTest;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

class DashboardIT extends ApiIntegrationTest {

    private UUID createProject(Session s, String name) throws Exception {
        JsonNode p = body(as(s, post("/api/v1/projects"), Map.of("name", name)).andExpect(status().isCreated()));
        return UUID.fromString(p.get("id").asText());
    }

    /** Seeds network features directly (the drawing API arrives in phase 4). */
    private void seed(UUID projectId) {
        jdbc.update("""
                INSERT INTO network_assets (project_id, asset_type, splitter_ratio, homes_count, geom) VALUES
                  (?, 'SPLITTER', '1:8', NULL, ST_SetSRID(ST_MakePoint(8.50, 47.30), 4326)),
                  (?, 'POLE',     NULL,  NULL, ST_SetSRID(ST_MakePoint(8.51, 47.31), 4326)),
                  (?, 'POLE',     NULL,  NULL, ST_SetSRID(ST_MakePoint(8.52, 47.32), 4326)),
                  (?, 'CUSTOMER', NULL,  4,    ST_SetSRID(ST_MakePoint(8.53, 47.33), 4326)),
                  (?, 'CUSTOMER', NULL,  NULL, ST_SetSRID(ST_MakePoint(8.54, 47.34), 4326))
                """, projectId, projectId, projectId, projectId, projectId);
        // ~1113 m along the equator + 10 m slack
        jdbc.update("""
                INSERT INTO cables (project_id, cable_type, slack_m, geom)
                VALUES (?, 'FEEDER', 10, ST_GeomFromText('LINESTRING(0 0, 0.01 0)', 4326))
                """, projectId);
        jdbc.update("""
                INSERT INTO surveys (project_id, title, status) VALUES
                  (?, 'a', 'APPROVED'), (?, 'b', 'ASSIGNED'), (?, 'c', 'ASSIGNED'), (?, 'd', 'SUBMITTED')
                """, projectId, projectId, projectId, projectId);
    }

    @Test
    void kpisAndChartsAggregateTheOrganization() throws Exception {
        Session admin = newOrganizationAdmin();
        UUID p = createProject(admin, "Seeded");
        seed(p);

        getAs(admin, "/api/v1/dashboard")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.kpis.totalProjects").value(1))
                .andExpect(jsonPath("$.kpis.splitters").value(1))
                .andExpect(jsonPath("$.kpis.poles").value(2))
                .andExpect(jsonPath("$.kpis.handholes").value(0))
                .andExpect(jsonPath("$.kpis.homesPassed").value(5))                 // 4 + 1 (null counts as one)
                .andExpect(jsonPath("$.kpis.totalFiberKm").value(Matchers.closeTo(1.12, 0.01)))
                .andExpect(jsonPath("$.kpis.surveyCompletionPercent").value(25.0))
                .andExpect(jsonPath("$.assetsByType.OLT").value(0))                 // zero-filled
                .andExpect(jsonPath("$.fiberKmByCableType.DROP").value(0.0))
                .andExpect(jsonPath("$.surveysByStatus.ASSIGNED").value(2))
                .andExpect(jsonPath("$.surveyTimeline.length()").value(12))
                .andExpect(jsonPath("$.surveyTimeline[11].created").value(4))     // all created this week
                .andExpect(jsonPath("$.recentProjects[0].name").value("Seeded"))
                .andExpect(jsonPath("$.recentActivity[0].action").value("CREATE"))
                // no boundary -> extent of the features (cable at 0,0 .. splitter at 8.5,47.3)
                .andExpect(jsonPath("$.projectExtents[0].bbox[0]").value(0.0))
                .andExpect(jsonPath("$.projectExtents[0].bbox[3]").value(Matchers.closeTo(47.34, 1e-9)));
    }

    @Test
    void homesPassedCountsOnlyCustomersInsideTheServiceArea() throws Exception {
        Session admin = newOrganizationAdmin();
        UUID p = createProject(admin, "Coverage");
        seed(p); // customers at (8.53, 47.33) with 4 homes and (8.54, 47.34) with 1
        // Two overlapping service areas both containing the first customer only.
        jdbc.update("""
                INSERT INTO zones (project_id, zone_type, geom) VALUES
                  (?, 'SERVICE_AREA', ST_GeomFromText('POLYGON((8.52 47.32, 8.535 47.32, 8.535 47.335, 8.52 47.335, 8.52 47.32))', 4326)),
                  (?, 'SERVICE_AREA', ST_GeomFromText('POLYGON((8.525 47.325, 8.535 47.325, 8.535 47.335, 8.525 47.335, 8.525 47.325))', 4326))
                """, p, p);
        getAs(admin, "/api/v1/dashboard?projectId=" + p).andExpect(jsonPath("$.kpis.homesPassed").value(4));
    }

    @Test
    void projectScopeAndOrganizationIsolation() throws Exception {
        Session admin = newOrganizationAdmin();
        UUID seeded = createProject(admin, "With data");
        UUID empty = createProject(admin, "Empty");
        seed(seeded);

        getAs(admin, "/api/v1/dashboard?projectId=" + empty)
                .andExpect(jsonPath("$.kpis.totalProjects").value(1))
                .andExpect(jsonPath("$.kpis.poles").value(0))
                .andExpect(jsonPath("$.kpis.surveyCompletionPercent").doesNotExist())
                .andExpect(jsonPath("$.projectExtents.length()").value(0));   // nothing to locate yet

        Session other = newOrganizationAdmin();
        getAs(other, "/api/v1/dashboard")
                .andExpect(jsonPath("$.kpis.totalProjects").value(0))
                .andExpect(jsonPath("$.kpis.poles").value(0))
                // Only its own sign-up shows: nothing leaks in from the first organization.
                .andExpect(jsonPath("$.recentActivity.length()").value(1))
                .andExpect(jsonPath("$.recentActivity[0].action").value("REGISTER"));
        getAs(other, "/api/v1/dashboard?projectId=" + seeded).andExpect(status().isNotFound());
    }
}
