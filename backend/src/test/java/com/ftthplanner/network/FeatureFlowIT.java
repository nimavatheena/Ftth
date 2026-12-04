package com.ftthplanner.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.support.ApiIntegrationTest;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class FeatureFlowIT extends ApiIntegrationTest {

    private Session admin;
    private String base;

    @BeforeEach
    void project() throws Exception {
        admin = newOrganizationAdmin();
        JsonNode p = body(as(admin, post("/api/v1/projects"), Map.of("name", "Network")).andExpect(status().isCreated()));
        base = "/api/v1/projects/" + p.get("id").asText();
    }

    private static Map<String, Object> feature(Map<String, Object> geometry, Map<String, Object> props) {
        return Map.of("type", "Feature", "geometry", geometry, "properties", props);
    }

    private static Map<String, Object> point(double lon, double lat) {
        return Map.of("type", "Point", "coordinates", List.of(lon, lat));
    }

    private static Map<String, Object> line(double... xy) {
        List<List<Double>> c = new java.util.ArrayList<>();
        for (int i = 0; i < xy.length; i += 2) {
            c.add(List.of(xy[i], xy[i + 1]));
        }
        return Map.of("type", "LineString", "coordinates", c);
    }

    private static Map<String, Object> props(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    @Test
    void createsEveryLayerAndComputesLengthAndArea() throws Exception {
        as(admin, post(base + "/assets"), feature(point(8.5, 47.3),
                props("assetType", "SPLITTER", "splitterRatio", "1:8", "name", "SP-1")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.type").value("Feature"))
                .andExpect(jsonPath("$.geometry.type").value("Point"))
                .andExpect(jsonPath("$.properties.layer").value("assets"))
                .andExpect(jsonPath("$.properties.capacity").value(8))
                .andExpect(jsonPath("$.properties.status").value("PLANNED"))
                .andExpect(jsonPath("$.properties.version").value(0));

        as(admin, post(base + "/cables"), feature(line(0, 0, 0.001, 0),
                props("cableType", "FEEDER", "coreCount", 96)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.properties.lengthM").value(closeTo(111.3, 0.5)))
                .andExpect(jsonPath("$.properties.fiberType").value("G.652D"))
                .andExpect(jsonPath("$.properties.slackM").value(0));

        as(admin, post(base + "/ducts"), feature(line(0, 0, 0, 0.001), props("ductType", "TRENCH")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.properties.lengthM").value(closeTo(110.6, 0.5)));

        Map<String, Object> square = Map.of("type", "Polygon", "coordinates", List.of(List.of(
                List.of(0, 0), List.of(0.001, 0), List.of(0.001, 0.001), List.of(0, 0.001), List.of(0, 0))));
        as(admin, post(base + "/zones"), feature(square, props("zoneType", "SERVICE_AREA")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.properties.areaM2").value(closeTo(12_309, 100)));
    }

    @Test
    void bboxReturnsOnlyVisibleFeatures() throws Exception {
        as(admin, post(base + "/assets"), feature(point(8.55, 47.37), props("assetType", "POLE")));
        as(admin, post(base + "/assets"), feature(point(9.50, 47.37), props("assetType", "POLE")));

        getAs(admin, base + "/assets?bbox=8.5,47.3,8.6,47.4")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("FeatureCollection"))
                .andExpect(jsonPath("$.features.length()").value(1))
                .andExpect(jsonPath("$.truncated").value(false));
        getAs(admin, base + "/assets").andExpect(jsonPath("$.features.length()").value(2));
        getAs(admin, base + "/assets?bbox=1,1,0,0").andExpect(status().isBadRequest());
    }

    /** The UI sends back the version from the last response; consecutive saves must never conflict. */
    @Test
    void consecutiveSavesWithReturnedVersionNeverConflict() throws Exception {
        record Case(String layer, Map<String, Object> geometry, String typeKey, String type) {}
        List<Case> cases = List.of(
                new Case("assets", point(0.0005, 0), "assetType", "POLE"),
                new Case("assets", point(0.001, 0), "assetType", "SPLITTER"),
                new Case("cables", line(0, 0, 0.001, 0), "cableType", "DROP"),
                new Case("ducts", line(0, 0, 0.001, 0), "ductType", "DUCT"));
        for (Case k : cases) {
            JsonNode f = body(as(admin, post(base + "/" + k.layer()),
                    feature(k.geometry(), props(k.typeKey(), k.type()))).andExpect(status().isCreated()));
            String url = base + "/" + k.layer() + "/" + f.get("id").asText();
            for (int i = 1; i <= 3; i++) {
                long v = f.at("/properties/version").asLong();
                f = body(as(admin, put(url), feature(k.geometry(), props(k.typeKey(), k.type(), "name", "n" + i, "version", v)))
                        .andExpect(status().isOk()));
                JsonNode stored = body(getAs(admin, url));
                assertThat(stored.at("/properties/version").asLong())
                        .as("%s %s save %d", k.layer(), k.type(), i)
                        .isEqualTo(f.at("/properties/version").asLong());
            }
        }
    }

    @Test
    void updateMovesGeometryAndRecomputesLengthWithOptimisticLocking() throws Exception {
        JsonNode c = body(as(admin, post(base + "/cables"),
                feature(line(0, 0, 0.001, 0), props("cableType", "DROP"))).andExpect(status().isCreated()));
        String url = base + "/cables/" + c.get("id").asText();

        JsonNode updated = body(as(admin, put(url), feature(line(0, 0, 0.002, 0),
                props("cableType", "DROP", "status", "BUILT", "version", 0))).andExpect(status().isOk()));
        assertThat(updated.at("/properties/lengthM").asDouble()).isBetween(222.0, 223.2);
        assertThat(updated.at("/properties/status").asText()).isEqualTo("BUILT");
        assertThat(updated.at("/properties/version").asLong()).isEqualTo(1);

        as(admin, put(url), feature(line(0, 0, 0.003, 0), props("cableType", "DROP", "version", 0)))
                .andExpect(status().isConflict());
        as(admin, put(url), feature(line(0, 0, 0.003, 0), props("cableType", "DROP")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidInputIsRejectedWithFieldErrors() throws Exception {
        // wrong geometry type for the layer
        as(admin, post(base + "/cables"), feature(point(0, 0), props("cableType", "FEEDER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("geometry must be a GeoJSON LineString"));
        // unknown enum value
        as(admin, post(base + "/assets"), feature(point(0, 0), props("assetType", "TOWER")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Invalid value for 'assetType'"));
        // bean validation -> per-field errors
        as(admin, post(base + "/assets"), feature(point(0, 0), props("assetType", "OLT", "capacity", -1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.capacity").exists());
        // missing type
        as(admin, post(base + "/zones"), feature(Map.of("type", "Polygon", "coordinates", List.of(List.of(
                List.of(0, 0), List.of(1, 0), List.of(1, 1), List.of(0, 0)))), props()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.zoneType").exists());
        // cross-field rule
        as(admin, post(base + "/assets"), feature(point(0, 0), props("assetType", "POLE", "splitterRatio", "1:8")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void viewersReadOnlyAndOtherOrganizationsSeeNothing() throws Exception {
        JsonNode a = body(as(admin, post(base + "/assets"), feature(point(0, 0), props("assetType", "POLE"))));
        Session viewer = member(admin, "VIEWER");
        getAs(viewer, base + "/assets").andExpect(jsonPath("$.features.length()").value(1));
        as(viewer, post(base + "/assets"), feature(point(0, 0), props("assetType", "POLE")))
                .andExpect(status().isForbidden());

        Session stranger = newOrganizationAdmin();
        getAs(stranger, base + "/assets").andExpect(status().isNotFound());
        as(stranger, delete(base + "/assets/" + a.get("id").asText())).andExpect(status().isNotFound());
    }

    @Test
    void deleteAndSearch() throws Exception {
        JsonNode fdt = body(as(admin, post(base + "/assets"),
                feature(point(8.5, 47.3), props("assetType", "FDT", "name", "Cabinet North", "code", "FDT-01"))));
        as(admin, post(base + "/cables"), feature(line(8.5, 47.3, 8.6, 47.3),
                props("cableType", "FEEDER", "name", "North feeder")));

        getAs(admin, base + "/features/search?q=north")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].layer").exists());
        getAs(admin, base + "/features/search?q=fdt-01")
                .andExpect(jsonPath("$[0].id").value(fdt.get("id").asText()))
                .andExpect(jsonPath("$[0].center[0]").value(8.5));
        as(admin, get(base + "/features/search").param("q", "%")).andExpect(jsonPath("$.length()").value(0));

        String url = base + "/assets/" + fdt.get("id").asText();
        as(admin, delete(url)).andExpect(status().isNoContent());
        getAs(admin, url).andExpect(status().isNotFound());
        Integer audited = jdbc.queryForObject(
                "SELECT count(*) FROM audit_log WHERE entity_type = 'ASSET' AND entity_id = ?::uuid",
                Integer.class, fdt.get("id").asText());
        assertThat(audited).isEqualTo(2); // CREATE + DELETE
    }
}
