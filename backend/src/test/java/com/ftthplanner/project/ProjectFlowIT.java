package com.ftthplanner.project;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.support.ApiIntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class ProjectFlowIT extends ApiIntegrationTest {

    private static final Map<String, Object> BOUNDARY = Map.of("type", "Polygon", "coordinates",
            List.of(List.of(List.of(8.5, 47.3), List.of(8.6, 47.3), List.of(8.6, 47.4), List.of(8.5, 47.4),
                    List.of(8.5, 47.3))));

    private Map<String, Object> project(String name) {
        Map<String, Object> m = new HashMap<>();
        m.put("name", name);
        m.put("areaName", "Zurich West");
        m.put("status", "DESIGN");
        return m;
    }

    private JsonNode create(Session s, Map<String, Object> req) throws Exception {
        return body(as(s, post("/api/v1/projects"), req).andExpect(status().isCreated()));
    }

    @Test
    void plannerCreatesProjectWithBoundaryAndBecomesOwner() throws Exception {
        Session admin = newOrganizationAdmin();
        Session planner = member(admin, "PLANNER");
        Map<String, Object> req = project("Zurich FTTH");
        req.put("boundary", BOUNDARY);

        as(planner, post("/api/v1/projects"), req)
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.owner.id").value(planner.userId().toString()))
                .andExpect(jsonPath("$.status").value("DESIGN"))
                .andExpect(jsonPath("$.boundary.type").value("Polygon"))
                .andExpect(jsonPath("$.boundary.coordinates[0][2][1]").value(47.4))
                .andExpect(jsonPath("$.canEdit").value(true))
                .andExpect(jsonPath("$.canDelete").value(true));
    }

    @Test
    void viewerCanReadButNotWrite() throws Exception {
        Session admin = newOrganizationAdmin();
        Session viewer = member(admin, "VIEWER");
        JsonNode p = create(admin, project("Read only"));

        getAs(viewer, "/api/v1/projects/" + p.get("id").asText())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canEdit").value(false))
                .andExpect(jsonPath("$.canDelete").value(false));
        as(viewer, post("/api/v1/projects"), project("Nope")).andExpect(status().isForbidden());
        as(viewer, delete("/api/v1/projects/" + p.get("id").asText())).andExpect(status().isForbidden());
    }

    @Test
    void updateUsesOptimisticLocking() throws Exception {
        Session admin = newOrganizationAdmin();
        JsonNode p = create(admin, project("Versioned"));
        String url = "/api/v1/projects/" + p.get("id").asText();
        long v0 = p.get("version").asLong();

        Map<String, Object> change = project("Versioned v2");
        change.put("version", v0);
        JsonNode updated = body(as(admin, put(url), change).andExpect(status().isOk()));
        assertThat(updated.get("version").asLong()).isGreaterThan(v0);
        assertThat(updated.get("name").asText()).isEqualTo("Versioned v2");

        // Someone still holding the old version gets a conflict.
        as(admin, put(url), change).andExpect(status().isConflict());

        Map<String, Object> noVersion = project("x");
        as(admin, put(url), noVersion).andExpect(status().isBadRequest());
    }

    @Test
    void invalidBoundaryIs400() throws Exception {
        Session admin = newOrganizationAdmin();
        Map<String, Object> req = project("Bad shape");
        req.put("boundary", Map.of("type", "Polygon", "coordinates",
                List.of(List.of(List.of(0, 0), List.of(1, 1), List.of(1, 0), List.of(0, 1), List.of(0, 0)))));
        as(admin, post("/api/v1/projects"), req)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("not a valid geometry")));
    }

    @Test
    void projectsAreInvisibleToOtherOrganizations() throws Exception {
        Session a = newOrganizationAdmin();
        Session b = newOrganizationAdmin();
        String id = create(a, project("Secret")).get("id").asText();

        getAs(b, "/api/v1/projects/" + id).andExpect(status().isNotFound());
        as(b, delete("/api/v1/projects/" + id)).andExpect(status().isNotFound());
        getAs(b, "/api/v1/projects").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void listFiltersByTextAndStatus() throws Exception {
        Session admin = newOrganizationAdmin();
        create(admin, project("North fibre ring"));
        Map<String, Object> south = project("South backbone");
        south.put("status", "COMPLETED");
        create(admin, south);

        getAs(admin, "/api/v1/projects?q=NORTH").andExpect(jsonPath("$.totalElements").value(1));
        getAs(admin, "/api/v1/projects?q=zurich").andExpect(jsonPath("$.totalElements").value(2));
        getAs(admin, "/api/v1/projects?status=COMPLETED")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].name").value("South backbone"));
        // LIKE wildcards in the search text are matched literally
        as(admin, get("/api/v1/projects").param("q", "100%")).andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void plannerCanEditAnyProjectButOnlyDeleteOwn() throws Exception {
        Session admin = newOrganizationAdmin();
        Session planner = member(admin, "PLANNER");
        JsonNode p = create(admin, project("Admin owned"));
        String url = "/api/v1/projects/" + p.get("id").asText();

        getAs(planner, url)
                .andExpect(jsonPath("$.canEdit").value(true))
                .andExpect(jsonPath("$.canDelete").value(false));
        as(planner, delete(url)).andExpect(status().isForbidden());

        as(admin, delete(url)).andExpect(status().isNoContent());
        getAs(admin, url).andExpect(status().isNotFound());
        Integer audited = jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE entity_id = ?::uuid AND action IN ('CREATE','DELETE')",
                Integer.class, p.get("id").asText());
        assertThat(audited).isEqualTo(2);
    }

    @Test
    void ownerMustBeAnActivePlannerOrAdmin() throws Exception {
        Session admin = newOrganizationAdmin();
        Session surveyor = member(admin, "SURVEYOR");
        Map<String, Object> req = project("Owned by surveyor?");
        req.put("ownerId", surveyor.userId().toString());
        as(admin, post("/api/v1/projects"), req).andExpect(status().isBadRequest());

        JsonNode candidates = body(getAs(admin, "/api/v1/projects/owner-candidates").andExpect(status().isOk()));
        assertThat(candidates.findValuesAsText("id")).contains(admin.userId().toString())
                .doesNotContain(surveyor.userId().toString());
    }
}
