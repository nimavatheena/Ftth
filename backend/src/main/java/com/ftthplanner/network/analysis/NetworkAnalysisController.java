package com.ftthplanner.network.analysis;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.network.domain.AssetType;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/projects/{projectId}/network")
@Tag(name = "Network logic", description = "Connectivity, splitter cascades, loss budgets, nearest assets")
public class NetworkAnalysisController {

    private final NetworkAnalysisService service;

    public NetworkAnalysisController(NetworkAnalysisService service) {
        this.service = service;
    }

    @GetMapping("/analysis")
    @Operation(summary = "Check the network: each customer's path from an OLT, splitter cascade, optical loss "
            + "budget, and issues (unconnected cables, unreachable customers, overloaded splitters…)")
    public AnalysisResult analysis(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable UUID projectId,
            @RequestParam(defaultValue = "28") double budgetDb,
            @RequestParam(defaultValue = "3") double marginDb,
            @RequestParam(defaultValue = "0.35") double attenuationDbPerKm,
            @RequestParam(defaultValue = "0.3") double connectorLossDb,
            @RequestParam(defaultValue = "0.1") double spliceLossDb,
            @RequestParam(defaultValue = "64") int maxSplit,
            @RequestParam(defaultValue = "2") int maxCascadeLevels) {
        return service.analyze(user, projectId, new LossBudget.Settings(budgetDb, marginDb, attenuationDbPerKm,
                connectorLossDb, spliceLossDb, maxSplit, maxCascadeLevels));
    }

    @GetMapping("/nearest")
    @Operation(summary = "Nearest assets to a point (KNN), optionally of given types; e.g. the closest FAT for a new customer")
    public List<NetworkAnalysisService.Nearby> nearest(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable UUID projectId,
            @RequestParam double lon,
            @RequestParam double lat,
            @RequestParam(required = false) Set<AssetType> types,
            @RequestParam(required = false) UUID exclude,
            @RequestParam(defaultValue = "5") int limit) {
        return service.nearest(user, projectId, lon, lat, types == null ? EnumSet.noneOf(AssetType.class) : types,
                exclude, limit);
    }
}
