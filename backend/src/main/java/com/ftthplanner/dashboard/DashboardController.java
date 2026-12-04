package com.ftthplanner.dashboard;

import com.ftthplanner.auth.AuthUser;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboard")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    @GetMapping
    @Operation(summary = "KPIs, chart data, recent projects/activity and project extents "
            + "for my organization, or one project with ?projectId=")
    public DashboardSummary summary(
            @AuthenticationPrincipal AuthUser user, @RequestParam(required = false) UUID projectId) {
        return service.summary(user, projectId);
    }
}
