package com.ftthplanner.network;

import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.geo.BoundingBox;
import com.ftthplanner.network.dto.FeatureRequest;
import com.ftthplanner.network.dto.SearchResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Network features of a project as GeoJSON. {layer} is one of assets, cables, ducts, zones;
 * geometry is Point, LineString, LineString, Polygon respectively (EPSG:4326).
 */
@RestController
@RequestMapping("/api/v1/projects/{projectId}")
@Tag(name = "Network features", description = "Assets (points), cables & ducts (lines), zones (polygons) as GeoJSON")
public class FeatureController {

    private static final String LAYER = "/{layer:" + Layer.PATH_PATTERN + "}";

    private final FeatureService features;
    private final FeatureSearchService search;

    public FeatureController(FeatureService features, FeatureSearchService search) {
        this.features = features;
        this.search = search;
    }

    @GetMapping(LAYER)
    @Operation(summary = "FeatureCollection of a layer; pass ?bbox=minLon,minLat,maxLon,maxLat to load only the "
            + "visible area. 'truncated': true means more than 5000 matched — zoom in.")
    public ObjectNode list(
            @AuthenticationPrincipal AuthUser user,
            @PathVariable UUID projectId,
            @PathVariable String layer,
            @Parameter(description = "minLon,minLat,maxLon,maxLat") @RequestParam(required = false) BoundingBox bbox) {
        return features.list(user, projectId, Layer.fromPath(layer), bbox);
    }

    @GetMapping(LAYER + "/{id}")
    public ObjectNode get(@AuthenticationPrincipal AuthUser user, @PathVariable UUID projectId,
            @PathVariable String layer, @PathVariable UUID id) {
        return features.get(user, projectId, Layer.fromPath(layer), id);
    }

    @PostMapping(LAYER)
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @Operation(summary = "Create a feature from a GeoJSON Feature (ADMIN, PLANNER)")
    public ResponseEntity<ObjectNode> create(@AuthenticationPrincipal AuthUser user, @PathVariable UUID projectId,
            @PathVariable String layer, @Valid @RequestBody FeatureRequest req) {
        ObjectNode created = features.create(user, projectId, Layer.fromPath(layer), req);
        URI location = URI.create("/api/v1/projects/" + projectId + "/" + layer + "/" + created.get("id").asText());
        return ResponseEntity.created(location).body(created);
    }

    @PutMapping(LAYER + "/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @Operation(summary = "Replace geometry and attributes (send properties.version; 409 if it changed)")
    public ObjectNode update(@AuthenticationPrincipal AuthUser user, @PathVariable UUID projectId,
            @PathVariable String layer, @PathVariable UUID id, @Valid @RequestBody FeatureRequest req) {
        return features.update(user, projectId, Layer.fromPath(layer), id, req);
    }

    @DeleteMapping(LAYER + "/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','PLANNER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthUser user, @PathVariable UUID projectId,
            @PathVariable String layer, @PathVariable UUID id) {
        features.delete(user, projectId, Layer.fromPath(layer), id);
    }

    @GetMapping("/features/search")
    @Operation(summary = "Find features by name or code across all layers (max 20)")
    public List<SearchResult> search(@AuthenticationPrincipal AuthUser user, @PathVariable UUID projectId,
            @RequestParam String q) {
        return search.search(user, projectId, q);
    }
}
