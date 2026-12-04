package com.ftthplanner.network;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.closeTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.support.ApiIntegrationTest;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

/** Connectivity, analysis, homes passed, nearest, import and export against real PostGIS. */
class NetworkLogicIT extends ApiIntegrationTest {

    private Session admin;
    private String base;

    // Coordinates along a street in Zurich (≈ 75 m per 0.001° lon here).
    static final double[] OLT = {8.4800, 47.3900};
    static final double[] FDT = {8.4860, 47.3900};
    static final double[] FAT = {8.4880, 47.3905};
    static final double[] HOME = {8.4882, 47.3908};

    @BeforeEach
    void setUp() throws Exception {
        admin = newOrganizationAdmin();
        base = "/api/v1/projects/" + body(as(admin, post("/api/v1/projects"), Map.of("name", "Logic"))).get("id").asText();
    }

    private String add(String layer, Map<String, Object> geometry, Object... props) throws Exception {
        Map<String, Object> p = new HashMap<>();
        for (int i = 0; i < props.length; i += 2) {
            p.put((String) props[i], props[i + 1]);
        }
        return body(as(admin, post(base + "/" + layer), Map.of("type", "Feature", "geometry", geometry, "properties", p))
                .andExpect(status().isCreated())).get("id").asText();
    }

    private static Map<String, Object> pt(double[] c) {
        return Map.of("type", "Point", "coordinates", List.of(c[0], c[1]));
    }

    private static Map<String, Object> line(double[]... cs) {
        List<List<Double>> l = new ArrayList<>();
        for (double[] c : cs) {
            l.add(List.of(c[0], c[1]));
        }
        return Map.of("type", "LineString", "coordinates", l);
    }

    /** OLT → feeder → FDT(1:8) → distribution → FAT(1:4) → drop → home. Returns ids. */
    private Map<String, String> buildTree() throws Exception {
        Map<String, String> ids = new HashMap<>();
        ids.put("olt", add("assets", pt(OLT), "assetType", "OLT", "name", "OLT-1"));
        ids.put("fdt", add("assets", pt(FDT), "assetType", "FDT", "name", "FDT-1"));
        ids.put("sp1", add("assets", pt(new double[] {FDT[0] + 0.00001, FDT[1]}), "assetType", "SPLITTER",
                "splitterRatio", "1:8", "name", "SP-1"));
        ids.put("fat", add("assets", pt(FAT), "assetType", "FAT", "name", "FAT-1"));
        ids.put("sp2", add("assets", pt(FAT), "assetType", "SPLITTER", "splitterRatio", "1:4", "name", "SP-2"));
        ids.put("home", add("assets", pt(HOME), "assetType", "CUSTOMER", "name", "Home 1", "homesCount", 6));
        ids.put("feeder", add("cables", line(OLT, FDT), "cableType", "FEEDER", "name", "Feeder"));
        ids.put("dist", add("cables", line(FDT, FAT), "cableType", "DISTRIBUTION", "name", "Dist"));
        ids.put("drop", add("cables", line(FAT, HOME), "cableType", "DROP", "name", "Drop"));
        return ids;
    }

    @Test
    void cableEndsAndSplittersAreLinkedAutomatically() throws Exception {
        Map<String, String> ids = buildTree();
        JsonNode feeder = body(getAs(admin, base + "/cables/" + ids.get("feeder")));
        assertThat(feeder.at("/properties/fromAssetId").asText()).isEqualTo(ids.get("olt"));
        // The FDT and its splitter share the spot: the splitter (the active element) wins.
        assertThat(feeder.at("/properties/toAssetId").asText()).isIn(ids.get("fdt"), ids.get("sp1"));
        JsonNode sp1 = body(getAs(admin, base + "/assets/" + ids.get("sp1")));
        assertThat(sp1.at("/properties/parentAssetId").asText()).isEqualTo(ids.get("fdt"));

        // Deleting the OLT disconnects the feeder's start.
        as(admin, delete(base + "/assets/" + ids.get("olt"))).andExpect(status().isNoContent());
        assertThat(body(getAs(admin, base + "/cables/" + ids.get("feeder"))).at("/properties/fromAssetId").isNull()).isTrue();
    }

    @Test
    void analysisComputesCascadeAndLossBudget() throws Exception {
        buildTree();
        getAs(admin, base + "/network/analysis")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.summary.customers").value(1))
                .andExpect(jsonPath("$.summary.connected").value(1))
                .andExpect(jsonPath("$.summary.pass").value(1))
                .andExpect(jsonPath("$.customers[0].label").value("Home 1"))
                .andExpect(jsonPath("$.customers[0].totalSplit").value("1:32"))
                .andExpect(jsonPath("$.customers[0].cableCount").value(3))
                .andExpect(jsonPath("$.customers[0].splitters.length()").value(2))
                // ≈ 0.68 km × 0.35 + 17.8 splitters + 1.8 connectors + 0.4 splices ≈ 20.24 dB
                .andExpect(jsonPath("$.customers[0].loss.totalDb").value(closeTo(20.24, 0.1)))
                .andExpect(jsonPath("$.issues.length()").value(0));

        // A tighter budget makes the same path fail.
        getAs(admin, base + "/network/analysis?budgetDb=19")
                .andExpect(jsonPath("$.customers[0].loss.status").value("FAIL"))
                .andExpect(jsonPath("$.issues[0].code").value("LOSS_BUDGET_EXCEEDED"));
        getAs(admin, base + "/network/analysis?budgetDb=-1").andExpect(status().isBadRequest());
    }

    @Test
    void unconnectedCableAndUnreachableCustomerAreReported() throws Exception {
        buildTree();
        add("assets", pt(new double[] {8.50, 47.40}), "assetType", "CUSTOMER", "name", "Orphan");
        add("cables", line(new double[] {8.51, 47.41}, new double[] {8.52, 47.41}), "cableType", "DROP", "name", "Loose");
        getAs(admin, base + "/network/analysis")
                .andExpect(jsonPath("$.summary.customers").value(2))
                .andExpect(jsonPath("$.summary.connected").value(1))
                .andExpect(jsonPath("$.issues[?(@.code == 'CUSTOMER_UNREACHABLE')]").exists())
                .andExpect(jsonPath("$.issues[?(@.code == 'CABLE_END_UNCONNECTED')]").exists());
    }

    @Test
    void zonesCountHomesPassedAutomatically() throws Exception {
        buildTree();
        String zone = add("zones", Map.of("type", "Polygon", "coordinates", List.of(List.of(
                List.of(8.487, 47.390), List.of(8.490, 47.390), List.of(8.490, 47.392), List.of(8.487, 47.392),
                List.of(8.487, 47.390)))), "zoneType", "FAT_ZONE");
        getAs(admin, base + "/zones/" + zone).andExpect(jsonPath("$.properties.homesPassed").value(6));

        // Adding a customer inside updates the zone (homes_count empty → counts as 1).
        add("assets", pt(new double[] {8.489, 47.391}), "assetType", "CUSTOMER");
        getAs(admin, base + "/zones/" + zone).andExpect(jsonPath("$.properties.homesPassed").value(7));
    }

    @Test
    void nearestFatForANewCustomer() throws Exception {
        Map<String, String> ids = buildTree();
        add("assets", pt(new double[] {8.50, 47.40}), "assetType", "FAT", "name", "Far FAT");
        as(admin, get(base + "/network/nearest").param("lon", "8.4883").param("lat", "47.3909")
                .param("types", "FAT").param("limit", "2"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(ids.get("fat")))
                // 0.0003° E (≈ 22.6 m at 47.39° N) and 0.0004° N (≈ 44.5 m) → ≈ 50 m geodesic
                .andExpect(jsonPath("$[0].distanceM").value(closeTo(50, 3)))
                .andExpect(jsonPath("$[1].name").value("Far FAT"));
    }

    @Test
    void exportsInAllThreeFormats() throws Exception {
        buildTree();
        JsonNode geojson = body(as(admin, get(base + "/export").param("format", "geojson"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("logic.geojson"))));
        assertThat(geojson.get("features")).hasSize(9);

        String kml = mvc.perform(get(base + "/export").param("format", "kml").header("Authorization", admin.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(kml).contains("<Placemark", "<name>SP-1</name>", "<Data name=\"splitterRatio\">");

        byte[] zip = mvc.perform(get(base + "/export").param("format", "shapefile").header("Authorization", admin.bearer()))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        List<String> names = new ArrayList<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = z.getNextEntry()) != null; ) {
                names.add(e.getName());
            }
        }
        assertThat(names).contains("assets.shp", "assets.dbf", "cables.shp", "cables.prj").doesNotContain("zones.shp");
    }

    @Test
    void importIsValidatedFirstAndAllOrNothing() throws Exception {
        String bad = """
                {"type":"FeatureCollection","features":[
                  {"type":"Feature","geometry":{"type":"Point","coordinates":[8.5,47.3]},"properties":{"assetType":"pole","name":"P1"}},
                  {"type":"Feature","geometry":{"type":"Point","coordinates":[8.5,47.3]},"properties":{"assetType":"tower","name":"P2"}},
                  {"type":"Feature","geometry":{"type":"MultiLineString","coordinates":[[[8.5,47.3],[8.6,47.3]],[[8.6,47.3],[8.7,47.3]]]},
                   "properties":{"cableType":"drop"}}
                ]}""";
        String url = base + "/import";
        // Real import of an invalid file: rejected, nothing written.
        mvc.perform(multipart(url).file(new MockMultipartFile("file", "net.geojson", "application/json", bad.getBytes()))
                        .param("dryRun", "false").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.imported").value(false))
                .andExpect(jsonPath("$.errorCount").value(1))
                .andExpect(jsonPath("$.errors[0].index").value(2))
                .andExpect(jsonPath("$.errors[0].name").value("P2"));
        getAs(admin, base + "/assets").andExpect(jsonPath("$.features.length()").value(0));

        String good = bad.replace("tower", "handhole");
        mvc.perform(multipart(url).file(new MockMultipartFile("file", "net.geojson", "application/json", good.getBytes()))
                        .header("Authorization", admin.bearer())) // dryRun defaults to true
                .andExpect(jsonPath("$.dryRun").value(true))
                .andExpect(jsonPath("$.byLayer.assets").value(2))
                .andExpect(jsonPath("$.byLayer.cables").value(2)) // MultiLineString split in two
                .andExpect(jsonPath("$.imported").value(false));
        mvc.perform(multipart(url).file(new MockMultipartFile("file", "net.geojson", "application/json", good.getBytes()))
                        .param("dryRun", "false").header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.imported").value(true));
        getAs(admin, base + "/cables")
                .andExpect(jsonPath("$.features.length()").value(2))
                .andExpect(jsonPath("$.features[0].properties.lengthM").isNumber());

        Session viewer = member(admin, "VIEWER");
        mvc.perform(multipart(url).file(new MockMultipartFile("file", "net.geojson", "application/json", good.getBytes()))
                        .header("Authorization", viewer.bearer()))
                .andExpect(status().isForbidden());
    }

    @Test
    void exportedKmlImportsBackIntoAnotherProject() throws Exception {
        buildTree();
        byte[] kml = mvc.perform(get(base + "/export").param("format", "kml").header("Authorization", admin.bearer()))
                .andReturn().getResponse().getContentAsByteArray();
        String other = "/api/v1/projects/" + body(as(admin, post("/api/v1/projects"), Map.of("name", "Copy"))).get("id").asText();
        mvc.perform(multipart(other + "/import").file(new MockMultipartFile("file", "logic.kml", "application/xml", kml))
                        .param("dryRun", "false").header("Authorization", admin.bearer()))
                .andExpect(jsonPath("$.imported").value(true))
                .andExpect(jsonPath("$.byLayer.assets").value(6))
                .andExpect(jsonPath("$.byLayer.cables").value(3));
        getAs(admin, other + "/network/analysis").andExpect(jsonPath("$.customers[0].totalSplit").value("1:32"));
    }
}
