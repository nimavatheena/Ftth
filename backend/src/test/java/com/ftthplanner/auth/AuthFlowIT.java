package com.ftthplanner.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ftthplanner.TestcontainersConfig;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** End-to-end auth flows against a real PostGIS (Testcontainers). Each test uses its own org/emails. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfig.class)
class AuthFlowIT {

    private static final String PASSWORD = "Fiber2026!";

    @Autowired
    MockMvc mvc;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate jdbc;

    // ---------------------------------------------------------------- helpers

    private String unique(String prefix) {
        return prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private ResultActions postJson(String url, Object body) throws Exception {
        return mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private ResultActions register(String email, String org) throws Exception {
        return postJson("/api/v1/auth/register", Map.of(
                "fullName", "Test User", "email", email, "organization", org,
                "password", PASSWORD, "confirmPassword", PASSWORD));
    }

    private ResultActions login(String email, String password) throws Exception {
        return postJson("/api/v1/auth/login", Map.of("email", email, "password", password, "rememberMe", false));
    }

    private JsonNode body(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString());
    }

    /** Registers a new organization; returns the ADMIN session. */
    private JsonNode newAdmin() throws Exception {
        return body(register(unique("admin") + "@example.com", unique("Org")).andExpect(status().isCreated()))
                .get("session");
    }

    private String bearer(JsonNode session) {
        return "Bearer " + session.get("accessToken").asText();
    }

    // ---------------------------------------------------------------- register

    @Test
    void firstUserOfNewOrganizationBecomesActiveAdmin() throws Exception {
        String email = unique("Founder") + "@Example.com";
        register(email, unique("Acme"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.session.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.session.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.session.user.email").value(email.toLowerCase()))
                .andExpect(jsonPath("$.session.user.roles[0]").value("ADMIN"));
    }

    @Test
    void joiningExistingOrganizationIsPendingAndCannotSignIn() throws Exception {
        String org = unique("Shared");
        register(unique("a") + "@example.com", org).andExpect(status().isCreated());

        String joiner = unique("b") + "@example.com";
        register(joiner, org.toUpperCase())   // organization match is case-insensitive
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING_APPROVAL"))
                .andExpect(jsonPath("$.session").doesNotExist());

        login(joiner, PASSWORD)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.detail").value(containsString("awaiting approval")));
    }

    @Test
    void duplicateEmailIsConflict() throws Exception {
        String email = unique("dup") + "@example.com";
        register(email, unique("Org")).andExpect(status().isCreated());
        register(email.toUpperCase(), unique("Org")).andExpect(status().isConflict());
    }

    @Test
    void registerValidationErrorsAreReportedPerField() throws Exception {
        postJson("/api/v1/auth/register", Map.of(
                "fullName", "", "email", "not-an-email", "organization", "X",
                "password", "short", "confirmPassword", "different"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.fullName").exists())
                .andExpect(jsonPath("$.errors.email").exists())
                .andExpect(jsonPath("$.errors.password").exists())
                .andExpect(jsonPath("$.errors.passwordConfirmed").value("Passwords do not match"));
    }

    // ---------------------------------------------------------------- login / me

    @Test
    void loginAndMe() throws Exception {
        String email = unique("me") + "@example.com";
        register(email, unique("Org")).andExpect(status().isCreated());

        JsonNode session = body(login(email, PASSWORD).andExpect(status().isOk()));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", bearer(session)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
    }

    @Test
    void wrongPasswordAndUnknownEmailGiveTheSameAnswer() throws Exception {
        String email = unique("pw") + "@example.com";
        register(email, unique("Org")).andExpect(status().isCreated());

        String wrongPw = body(login(email, "Wrong123!").andExpect(status().isUnauthorized())).get("detail").asText();
        String unknown = body(login(unique("nobody") + "@example.com", PASSWORD)
                .andExpect(status().isUnauthorized())).get("detail").asText();
        assertThat(wrongPw).isEqualTo(unknown).isEqualTo("Invalid email or password.");
    }

    @Test
    void repeatedFailuresAreThrottled() throws Exception {
        String email = unique("brute") + "@example.com";
        register(email, unique("Org")).andExpect(status().isCreated());
        for (int i = 0; i < 5; i++) {
            login(email, "Wrong123!").andExpect(status().isUnauthorized());
        }
        // Even the correct password is refused while throttled.
        login(email, PASSWORD).andExpect(status().isTooManyRequests());
    }

    @Test
    void protectedEndpointWithoutTokenIs401ProblemJson() throws Exception {
        mvc.perform(get("/api/v1/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer garbage"))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- refresh / logout

    @Test
    void refreshRotatesAndReuseRevokesTheWholeSession() throws Exception {
        JsonNode session = newAdmin();
        String first = session.get("refreshToken").asText();

        JsonNode rotated = body(postJson("/api/v1/auth/refresh", Map.of("refreshToken", first))
                .andExpect(status().isOk()));
        String second = rotated.get("refreshToken").asText();
        assertThat(second).isNotEqualTo(first);
        assertThat(rotated.get("refreshTokenExpiresAt").asText())
                .as("absolute session expiry is kept across rotation")
                .isEqualTo(session.get("refreshTokenExpiresAt").asText());

        // Within the grace window a replayed token is rejected but the session survives (multi-tab race).
        postJson("/api/v1/auth/refresh", Map.of("refreshToken", first)).andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/refresh", Map.of("refreshToken", second)).andExpect(status().isOk());
    }

    @Test
    void replayAfterGraceWindowRevokesEverySession() throws Exception {
        JsonNode session = newAdmin();
        String first = session.get("refreshToken").asText();
        String second = body(postJson("/api/v1/auth/refresh", Map.of("refreshToken", first))).get("refreshToken")
                .asText();

        // Pretend the rotation happened a minute ago.
        jdbc.update("UPDATE refresh_tokens SET revoked_at = now() - interval '1 minute' WHERE revoked_at IS NOT NULL"
                + " AND user_id = (SELECT id FROM users WHERE email = ?)", session.get("user").get("email").asText());

        postJson("/api/v1/auth/refresh", Map.of("refreshToken", first)).andExpect(status().isUnauthorized());
        postJson("/api/v1/auth/refresh", Map.of("refreshToken", second)).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutRevokesRefreshToken() throws Exception {
        String refresh = newAdmin().get("refreshToken").asText();
        postJson("/api/v1/auth/logout", Map.of("refreshToken", refresh)).andExpect(status().isNoContent());
        postJson("/api/v1/auth/refresh", Map.of("refreshToken", refresh)).andExpect(status().isUnauthorized());
        // idempotent
        postJson("/api/v1/auth/logout", Map.of("refreshToken", refresh)).andExpect(status().isNoContent());
    }

    // ---------------------------------------------------------------- user admin + roles

    @Test
    void adminApprovesJoinerAndAssignsRole() throws Exception {
        String org = unique("Team");
        JsonNode admin = body(register(unique("boss") + "@example.com", org)).get("session");
        String joiner = unique("tech") + "@example.com";
        register(joiner, org).andExpect(status().isCreated());

        JsonNode list = body(mvc.perform(get("/api/v1/users").param("q", "tech")
                        .header("Authorization", bearer(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1)));
        String joinerId = list.get("content").get(0).get("id").asText();

        mvc.perform(patch("/api/v1/users/" + joinerId)
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":true,\"roles\":[\"SURVEYOR\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.roles[0]").value("SURVEYOR"));

        JsonNode surveyor = body(login(joiner, PASSWORD).andExpect(status().isOk()));
        // Non-admins can't administer users.
        mvc.perform(get("/api/v1/users").header("Authorization", bearer(surveyor)))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCannotSeeOrEditOtherOrganizations() throws Exception {
        JsonNode adminA = newAdmin();
        JsonNode adminB = newAdmin();
        String userB = adminB.get("user").get("id").asText();

        mvc.perform(patch("/api/v1/users/" + userB)
                        .header("Authorization", bearer(adminA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void adminCannotLockThemselvesOut() throws Exception {
        JsonNode admin = newAdmin();
        String self = admin.get("user").get("id").asText();
        mvc.perform(patch("/api/v1/users/" + self)
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"VIEWER\"]}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/users/" + self)
                        .header("Authorization", bearer(admin))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownSortPropertyIs400() throws Exception {
        mvc.perform(get("/api/v1/users").param("sort", "passwordHashX")
                        .header("Authorization", bearer(newAdmin())))
                .andExpect(status().isBadRequest());
    }
}
