package com.ftthplanner.system;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ftthplanner.auth.JwtService;
import com.ftthplanner.common.geo.BoundingBox;
import com.ftthplanner.config.AppProperties;
import com.ftthplanner.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Web-layer slice: security rules, CORS and error mapping, without a database. */
@WebMvcTest(controllers = {SystemController.class, SystemControllerTest.BboxEchoController.class})
@Import(SystemControllerTest.Config.class)
class SystemControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    SystemInfoService systemInfoService;

    @Test
    void systemInfoIsPublic() throws Exception {
        when(systemInfoService.info())
                .thenReturn(new SystemInfoResponse("ftth-planner", "v1", "16.4", "3.4.3", "6"));

        mvc.perform(get("/api/v1/system/info"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postgisVersion").value("3.4.3"))
                .andExpect(jsonPath("$.schemaVersion").value("6"));
    }

    @Test
    void otherApiPathsRequireAuthentication() throws Exception {
        mvc.perform(get("/api/v1/projects")).andExpect(status().isUnauthorized());
    }

    @Test
    void validBboxIsBound() throws Exception {
        mvc.perform(get("/api/v1/system/test-bbox").param("bbox", "8.5,47.3,8.6,47.4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minX").value(8.5))
                .andExpect(jsonPath("$.maxY").value(47.4));
    }

    @Test
    void malformedBboxReturnsProblemDetailWithReason() throws Exception {
        mvc.perform(get("/api/v1/system/test-bbox").param("bbox", "10,0,5,1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("bbox must satisfy minx < maxx and miny < maxy"));
    }

    @Test
    void corsPreflightFromAllowedOriginSucceeds() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/v1/system/info")
                        .header("Origin", "http://localhost:4200")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isOk());
    }

    @Test
    void corsPreflightFromUnknownOriginIsRejected() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .options("/api/v1/system/info")
                        .header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
    }

    @TestConfiguration
    @EnableConfigurationProperties(AppProperties.class)
    // Nested test controllers are skipped by component scanning, so register it explicitly.
    @Import({SecurityConfig.class, JwtService.class, BboxEchoController.class})
    static class Config {}

    /** Test-only endpoint under a public path to exercise the bbox converter end to end. */
    @RestController
    static class BboxEchoController {
        @GetMapping("/api/v1/system/test-bbox")
        BoundingBox echo(@RequestParam BoundingBox bbox) {
            return bbox;
        }
    }
}
