package com.ftthplanner.survey;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.support.ApiIntegrationTest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mock.web.MockMultipartFile;

class SurveyFlowIT extends ApiIntegrationTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F'};

    @Value("${app.storage.photo-dir}")
    String photoDir;

    private Session admin;
    private Session planner;
    private Session surveyor;
    private String projectId;

    @BeforeEach
    void setUp() throws Exception {
        admin = newOrganizationAdmin();
        planner = member(admin, "PLANNER");
        surveyor = member(admin, "SURVEYOR");
        projectId = body(as(planner, post("/api/v1/projects"), Map.of("name", "Survey project"))).get("id").asText();
    }

    private JsonNode createSurvey(String title) throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("title", title);
        req.put("assigneeId", surveyor.userId().toString());
        req.put("dueDate", "2030-01-31");
        req.put("area", Map.of("type", "Polygon", "coordinates", List.of(List.of(
                List.of(8.5, 47.3), List.of(8.6, 47.3), List.of(8.6, 47.4), List.of(8.5, 47.3)))));
        return body(as(planner, post("/api/v1/projects/" + projectId + "/surveys"), req)
                .andExpect(status().isCreated()));
    }

    private Map<String, Object> point(double lon, double lat, Object... props) {
        Map<String, Object> p = new HashMap<>();
        for (int i = 0; i < props.length; i += 2) {
            p.put((String) props[i], props[i + 1]);
        }
        return Map.of("type", "Feature", "geometry", Map.of("type", "Point", "coordinates", List.of(lon, lat)),
                "properties", p);
    }

    private JsonNode transition(Session s, String surveyId, String action, String comment, int expected)
            throws Exception {
        Map<String, Object> req = new HashMap<>();
        req.put("action", action);
        if (comment != null) {
            req.put("comment", comment);
        }
        return body(as(s, post("/api/v1/surveys/" + surveyId + "/transitions"), req)
                .andExpect(status().is(expected)));
    }

    @Test
    void fullWorkflowWithRejectionAndApproval() throws Exception {
        JsonNode survey = createSurvey("Block A");
        String id = survey.get("id").asText();
        assertThat(survey.get("status").asText()).isEqualTo("ASSIGNED");
        assertThat(survey.at("/permissions/canCapture").asBoolean()).isFalse(); // planner isn't the assignee

        getAs(surveyor, "/api/v1/surveys?mine=true")
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].permissions.canCapture").value(true));

        // Nothing captured yet: submit isn't possible.
        transition(surveyor, id, "START", null, 200);
        transition(surveyor, id, "SUBMIT", null, 400);

        // Capture (client-generated id) — and the same request again is idempotent.
        String pointId = UUID.randomUUID().toString();
        Map<String, Object> p = point(8.55, 47.35, "poleCondition", "GOOD", "buildingType", "MDU", "homesCount", 12,
                "gpsAccuracyM", 4.5, "capturedAt", "2026-11-02T08:30:00Z");
        as(surveyor, put("/api/v1/surveys/" + id + "/points/" + pointId), p).andExpect(status().isOk())
                .andExpect(jsonPath("$.properties.homesCount").value(12))
                .andExpect(jsonPath("$.properties.capturedAt").value("2026-11-02T08:30:00Z"));
        as(surveyor, put("/api/v1/surveys/" + id + "/points/" + pointId), p).andExpect(status().isOk());
        getAs(planner, "/api/v1/surveys/" + id + "/points").andExpect(jsonPath("$.features.length()").value(1));

        // Reviews: not by the assignee, rejection needs a reason.
        transition(surveyor, id, "SUBMIT", null, 200);
        as(surveyor, put("/api/v1/surveys/" + id + "/points/" + UUID.randomUUID()), point(8.56, 47.36))
                .andExpect(status().isConflict()); // closed while submitted
        transition(surveyor, id, "APPROVE", null, 403);
        transition(planner, id, "REJECT", null, 400);
        JsonNode rejected = transition(planner, id, "REJECT", "Pole condition missing on the east side", 200);
        assertThat(rejected.get("reviewComment").asText()).contains("east side");

        // Capturing again reopens it automatically.
        as(surveyor, put("/api/v1/surveys/" + id + "/points/" + UUID.randomUUID()), point(8.57, 47.36,
                "poleCondition", "POOR")).andExpect(status().isOk());
        getAs(surveyor, "/api/v1/surveys/" + id).andExpect(jsonPath("$.status").value("IN_PROGRESS"));

        transition(surveyor, id, "SUBMIT", null, 200);
        JsonNode approved = transition(planner, id, "APPROVE", null, 200);
        assertThat(approved.get("status").asText()).isEqualTo("APPROVED");
        assertThat(approved.at("/reviewer/id").asText()).isEqualTo(planner.userId().toString());
        assertThat(approved.get("pointCount").asLong()).isEqualTo(2);

        // Dashboard counts it as completed.
        getAs(planner, "/api/v1/dashboard?projectId=" + projectId)
                .andExpect(jsonPath("$.kpis.surveyCompletionPercent").value(100.0));
    }

    @Test
    void photosAreTypeCheckedStoredAndServed() throws Exception {
        String id = createSurvey("Photos").get("id").asText();
        String pointId = UUID.randomUUID().toString();
        as(surveyor, put("/api/v1/surveys/" + id + "/points/" + pointId), point(8.55, 47.35)).andExpect(status().isOk());
        String upload = "/api/v1/surveys/" + id + "/points/" + pointId + "/photos";

        // A "jpg" that is really HTML is refused.
        mvc.perform(multipart(upload).file(new MockMultipartFile("file", "evil.jpg", "image/jpeg",
                        "<html><script>alert(1)</script>".getBytes()))
                        .header("Authorization", surveyor.bearer()))
                .andExpect(status().isBadRequest());

        JsonNode photo = body(mvc.perform(multipart(upload)
                        .file(new MockMultipartFile("file", "../../pole 7.jpeg", "application/octet-stream", JPEG))
                        .param("caption", "Pole 7, cracked")
                        .header("Authorization", surveyor.bearer()))
                .andExpect(status().isCreated()));
        assertThat(photo.get("contentType").asText()).isEqualTo("image/jpeg");

        mvc.perform(get("/api/v1/surveys/" + id + "/photos/" + photo.get("id").asText())
                        .header("Authorization", planner.bearer()))
                .andExpect(status().isOk())
                .andExpect(content().contentType("image/jpeg"))
                .andExpect(content().bytes(JPEG));

        getAs(planner, "/api/v1/surveys/" + id + "/points")
                .andExpect(jsonPath("$.features[0].properties.photos[0].caption").value("Pole 7, cracked"));
        Path surveyDir = Path.of(photoDir, "surveys", id);
        assertThat(surveyDir).exists();

        // Deleting the survey removes the files too (after commit).
        as(planner, delete("/api/v1/surveys/" + id)).andExpect(status().isNoContent());
        assertThat(Files.exists(surveyDir)).isFalse();
    }

    @Test
    void onlyTheAssigneeCapturesAndOnlyPlannersManageTasks() throws Exception {
        String id = createSurvey("Rights").get("id").asText();
        Session otherSurveyor = member(admin, "SURVEYOR");
        Session viewer = member(admin, "VIEWER");

        as(otherSurveyor, put("/api/v1/surveys/" + id + "/points/" + UUID.randomUUID()), point(8.5, 47.3))
                .andExpect(status().isForbidden());
        as(viewer, post("/api/v1/projects/" + projectId + "/surveys"), Map.of("title", "x"))
                .andExpect(status().isForbidden());
        getAs(viewer, "/api/v1/surveys/" + id).andExpect(status().isOk());

        // Assignee must be able to do field work.
        as(planner, post("/api/v1/projects/" + projectId + "/surveys"),
                Map.of("title", "Bad", "assigneeId", viewer.userId().toString()))
                .andExpect(status().isBadRequest());

        Session stranger = newOrganizationAdmin();
        getAs(stranger, "/api/v1/surveys/" + id).andExpect(status().isNotFound());
        getAs(stranger, "/api/v1/surveys").andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void networkMapOverlayShowsPointsWithSurveyStatus() throws Exception {
        String id = createSurvey("Overlay").get("id").asText();
        as(surveyor, put("/api/v1/surveys/" + id + "/points/" + UUID.randomUUID()), point(8.55, 47.35,
                "buildingType", "SDU")).andExpect(status().isOk());

        getAs(planner, "/api/v1/projects/" + projectId + "/survey-points?bbox=8.5,47.3,8.6,47.4")
                .andExpect(jsonPath("$.features.length()").value(1))
                .andExpect(jsonPath("$.features[0].properties.surveyStatus").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.features[0].properties.surveyTitle").value("Overlay"));
        getAs(planner, "/api/v1/projects/" + projectId + "/survey-points?bbox=0,0,1,1")
                .andExpect(jsonPath("$.features.length()").value(0));
    }
}
