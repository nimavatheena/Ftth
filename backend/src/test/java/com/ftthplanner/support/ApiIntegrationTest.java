package com.ftthplanner.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ftthplanner.TestcontainersConfig;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Base for API integration tests: real PostGIS, MockMvc, and helpers to create orgs and members. */
@SpringBootTest(properties = "app.storage.photo-dir=${java.io.tmpdir}/ftth-it-photos")
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
public abstract class ApiIntegrationTest {

    protected static final String PASSWORD = "Fiber2026!";

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper json;

    @Autowired
    protected JdbcTemplate jdbc;

    /** A signed-in user: their session and the organization name. */
    public record Session(String accessToken, UUID userId, UUID organizationId, String organization) {
        public String bearer() {
            return "Bearer " + accessToken;
        }
    }

    protected static String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    /** Registers a brand-new organization and returns its ADMIN. */
    protected Session newOrganizationAdmin() throws Exception {
        String org = unique("Org");
        JsonNode s = body(postJson("/api/v1/auth/register", registration(unique("admin") + "@example.com", org))
                .andExpect(status().isCreated())).get("session");
        return session(s, org);
    }

    /** Adds an approved member with the given role to the admin's organization. */
    protected Session member(Session admin, String role) throws Exception {
        String email = unique(role.toLowerCase()) + "@example.com";
        postJson("/api/v1/auth/register", registration(email, admin.organization())).andExpect(status().isCreated());
        UUID id = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", UUID.class, email);
        mvc.perform(patch("/api/v1/users/" + id).header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"roles\":[\"" + role + "\"]}"))
                .andExpect(status().isOk());
        JsonNode s = body(postJson("/api/v1/auth/login", Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isOk()));
        return session(s, admin.organization());
    }

    protected ResultActions postJson(String url, Object body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    protected ResultActions as(Session s, MockHttpServletRequestBuilder req) throws Exception {
        return mvc.perform(req.header("Authorization", s.bearer()));
    }

    protected ResultActions as(Session s, MockHttpServletRequestBuilder req, Object body) throws Exception {
        return mvc.perform(req.header("Authorization", s.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    protected ResultActions getAs(Session s, String url) throws Exception {
        return as(s, get(url));
    }

    protected JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private static Map<String, Object> registration(String email, String org) {
        return Map.of("fullName", "Test " + email.substring(0, email.indexOf('@')), "email", email,
                "organization", org, "password", PASSWORD, "confirmPassword", PASSWORD);
    }

    private static Session session(JsonNode s, String org) {
        JsonNode user = s.get("user");
        return new Session(s.get("accessToken").asText(), UUID.fromString(user.get("id").asText()),
                UUID.fromString(user.get("organizationId").asText()), org);
    }
}
