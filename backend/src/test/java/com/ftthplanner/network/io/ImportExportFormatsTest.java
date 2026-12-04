package com.ftthplanner.network.io;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.network.Layer;
import com.ftthplanner.network.io.FeatureReader.Format;
import com.ftthplanner.network.io.FeatureReader.RawFeature;
import com.ftthplanner.network.io.ImportExportService.ImportOptions;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;

class ImportExportFormatsTest {

    private final ObjectMapper json = new ObjectMapper();
    private static final ImportOptions DEFAULTS = new ImportOptions(true, null, "cables", null, null, null);

    private ObjectNode feature(String json) throws Exception {
        return (ObjectNode) this.json.readTree(json);
    }

    private List<ObjectNode> sample() throws Exception {
        return List.of(
                feature("""
                        {"type":"Feature","id":"a1","geometry":{"type":"Point","coordinates":[8.5,47.3]},
                         "properties":{"layer":"assets","assetType":"SPLITTER","name":"Zürich & <Co>","splitterRatio":"1:8","capacity":8}}"""),
                feature("""
                        {"type":"Feature","id":"c1","geometry":{"type":"LineString","coordinates":[[8.5,47.3],[8.6,47.31]]},
                         "properties":{"layer":"cables","cableType":"FEEDER","coreCount":96,"lengthM":7612.5}}"""),
                feature("""
                        {"type":"Feature","id":"z1","geometry":{"type":"Polygon","coordinates":[[[0,0],[1,0],[1,1],[0,1],[0,0]]]},
                         "properties":{"layer":"zones","zoneType":"SERVICE_AREA","homesPassed":12}}"""));
    }

    // ------------------------------------------------------------------ KML

    @Test
    void kmlRoundTripKeepsGeometryAndAttributes() throws Exception {
        byte[] kml = KmlWriter.write("Test <project>", sample());
        String text = new String(kml, StandardCharsets.UTF_8);
        assertThat(text).contains("<Folder><name>assets</name>", "Zürich &amp; &lt;Co&gt;", "8.5,47.3");

        List<RawFeature> back = FeatureReader.read(kml, Format.KML, json);
        assertThat(back).hasSize(3);
        RawFeature splitter = back.stream().filter(r -> "Point".equals(r.geometry().path("type").asText())).findFirst().orElseThrow();
        assertThat(splitter.properties().get("name").asText()).isEqualTo("Zürich & <Co>");
        assertThat(splitter.properties().get("splitterRatio").asText()).isEqualTo("1:8");
        RawFeature zone = back.stream().filter(r -> "Polygon".equals(r.geometry().path("type").asText())).findFirst().orElseThrow();
        assertThat(zone.geometry().path("coordinates").get(0)).hasSize(5);
    }

    @Test
    void kmlWithDoctypeIsRejected() {
        String xxe = """
                <?xml version="1.0"?>
                <!DOCTYPE kml [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
                <kml xmlns="http://www.opengis.net/kml/2.2"><Placemark><name>&xxe;</name>
                <Point><coordinates>0,0</coordinates></Point></Placemark></kml>""";
        assertThatThrownBy(() -> FeatureReader.read(xxe.getBytes(StandardCharsets.UTF_8), Format.KML, json))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("DOCTYPE");
    }

    @Test
    void kmzAndMultiGeometryAndSchemaData() throws Exception {
        String kml = """
                <kml xmlns="http://www.opengis.net/kml/2.2"><Document><Placemark>
                  <name>Two poles</name>
                  <ExtendedData><SchemaData><SimpleData name="assetType">pole</SimpleData></SchemaData></ExtendedData>
                  <MultiGeometry>
                    <Point><coordinates>8.1,47.1,430</coordinates></Point>
                    <Point><coordinates>8.2,47.2</coordinates></Point>
                  </MultiGeometry>
                </Placemark></Document></kml>""";
        ByteArrayOutputStream zipped = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(zipped)) {
            z.putNextEntry(new ZipEntry("doc.kml"));
            z.write(kml.getBytes(StandardCharsets.UTF_8));
        }
        List<RawFeature> raws = FeatureReader.read(zipped.toByteArray(), Format.KMZ, json);
        assertThat(raws).hasSize(2);
        assertThat(raws.get(0).properties().get("assetType").asText()).isEqualTo("pole");
        assertThat(raws.get(0).geometry().path("coordinates").get(0).asDouble()).isEqualTo(8.1);
    }

    // ------------------------------------------------------------------ GeoJSON + layer rules

    @Test
    void geoJsonMultiGeometriesAreSplitAndLayersInferred() throws Exception {
        String fc = """
                {"type":"FeatureCollection","features":[
                  {"type":"Feature","geometry":{"type":"MultiLineString","coordinates":[[[0,0],[1,1]],[[2,2],[3,3]]]},
                   "properties":{"cableType":"drop"}},
                  {"type":"Feature","geometry":{"type":"Point","coordinates":[0,0]},"properties":{"name":"untyped"}},
                  {"type":"Feature","geometry":null,"properties":{}}
                ]}""";
        List<RawFeature> raws = FeatureReader.read(fc.getBytes(StandardCharsets.UTF_8), Format.GEOJSON, json);
        assertThat(raws).hasSize(4);
        assertThat(raws.get(0).index()).isEqualTo(1);
        assertThat(raws.get(1).index()).isEqualTo(1);

        ObjectNode p = raws.get(0).properties().deepCopy();
        assertThat(ImportExportService.resolveLayer(raws.get(0), p, DEFAULTS)).isEqualTo(Layer.CABLES);
        ImportExportService.normalize(p, Layer.CABLES, DEFAULTS);
        assertThat(p.get("cableType").asText()).isEqualTo("DROP");

        // Untyped point: no default given -> stays untyped (validation reports it later)…
        ObjectNode untyped = raws.get(2).properties().deepCopy();
        ImportExportService.normalize(untyped, Layer.ASSETS, DEFAULTS);
        assertThat(untyped.has("assetType")).isFalse();
        // …or takes the default.
        ImportExportService.normalize(untyped, Layer.ASSETS, new ImportOptions(true, "pole", "cables", null, null, null));
        assertThat(untyped.get("assetType").asText()).isEqualTo("POLE");

        assertThatThrownBy(() -> ImportExportService.resolveLayer(raws.get(3), raws.get(3).properties(), DEFAULTS))
                .hasMessageContaining("no geometry");
    }

    @Test
    void geometryMustFitTheLayer() throws Exception {
        RawFeature point = new RawFeature(1, json.readTree("{\"type\":\"Point\",\"coordinates\":[0,0]}"),
                (ObjectNode) json.readTree("{\"layer\":\"zones\"}"));
        assertThatThrownBy(() -> ImportExportService.resolveLayer(point, point.properties(), DEFAULTS))
                .hasMessageContaining("can't go on the zones layer");
    }

    @Test
    void foreignIdsAndComputedValuesAreDropped() throws Exception {
        ObjectNode p = (ObjectNode) json.readTree(
                "{\"id\":\"x\",\"version\":4,\"lengthM\":10,\"fromAssetId\":\"y\",\"status\":\"under construction\"}");
        ImportExportService.normalize(p, Layer.CABLES, DEFAULTS);
        assertThat(p.has("id")).isFalse();
        assertThat(p.has("version")).isFalse();
        assertThat(p.has("fromAssetId")).isFalse();
        assertThat(p.get("status").asText()).isEqualTo("UNDER_CONSTRUCTION");
    }

    @Test
    void fileTypeFromName() {
        assertThat(Format.fromFileName("Network.GeoJSON")).isEqualTo(Format.GEOJSON);
        assertThat(Format.fromFileName("x.kmz")).isEqualTo(Format.KMZ);
        assertThatThrownBy(() -> Format.fromFileName("x.shp")).isInstanceOf(BadRequestException.class);
        assertThat(ImportExportService.slug("Zürich West — FTTH!")).isEqualTo("zurich-west-ftth");
    }

    // ------------------------------------------------------------------ Shapefile

    @Test
    void shapefileZipHasValidHeadersAndRecords() throws Exception {
        byte[] zip = ShapefileWriter.zip(List.of(
                new ShapefileWriter.Layer("assets", ShapefileWriter.POINT,
                        List.of(new ShapefileWriter.Field("ID", 'C', 36, 0, "id"),
                                new ShapefileWriter.Field("NAME", 'C', 10, 0, "name"),
                                new ShapefileWriter.Field("CAPACITY", 'N', 10, 0, "capacity")),
                        List.of(sample().get(0))),
                new ShapefileWriter.Layer("zones", ShapefileWriter.POLYGON,
                        List.of(new ShapefileWriter.Field("ID", 'C', 36, 0, "id")), List.of(sample().get(2))),
                new ShapefileWriter.Layer("ducts", ShapefileWriter.POLYLINE, List.of(), List.of())));

        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                files.put(e.getName(), z.readAllBytes());
            }
        }
        assertThat(files.keySet()).containsExactlyInAnyOrder(
                "assets.shp", "assets.shx", "assets.dbf", "assets.prj", "assets.cpg",
                "zones.shp", "zones.shx", "zones.dbf", "zones.prj", "zones.cpg"); // empty layer skipped

        ByteBuffer shp = ByteBuffer.wrap(files.get("assets.shp"));
        assertThat(shp.order(ByteOrder.BIG_ENDIAN).getInt(0)).isEqualTo(9994);
        assertThat(shp.order(ByteOrder.BIG_ENDIAN).getInt(24) * 2).isEqualTo(files.get("assets.shp").length);
        assertThat(shp.order(ByteOrder.LITTLE_ENDIAN).getInt(32)).isEqualTo(ShapefileWriter.POINT);
        assertThat(shp.order(ByteOrder.LITTLE_ENDIAN).getDouble(100 + 8 + 4)).isEqualTo(8.5); // first X

        ByteBuffer dbf = ByteBuffer.wrap(files.get("assets.dbf")).order(ByteOrder.LITTLE_ENDIAN);
        assertThat(dbf.get(0)).isEqualTo((byte) 0x03);
        assertThat(dbf.getInt(4)).as("record count").isEqualTo(1);
        // UTF-8 text is cut on character boundaries: 'ü' is 2 bytes (bytes 2–3 of "Zürich").
        assertThat(ShapefileWriter.truncateUtf8("Zürich", 2)).isEqualTo("Z".getBytes(StandardCharsets.UTF_8));
        assertThat(ShapefileWriter.truncateUtf8("Zürich", 3)).isEqualTo("Zü".getBytes(StandardCharsets.UTF_8));
        assertThat(ShapefileWriter.truncateUtf8("Zürich", 100)).isEqualTo("Zürich".getBytes(StandardCharsets.UTF_8));
        assertThat(new String(files.get("zones.cpg"), StandardCharsets.US_ASCII)).isEqualTo("UTF-8");
    }

    @Test
    void polygonRingsUseShapefileOrientation() {
        // GeoJSON outer ring is counter-clockwise; Shapefile wants clockwise.
        List<double[]> ccw = new ArrayList<>(List.of(new double[] {0, 0}, new double[] {1, 0}, new double[] {1, 1},
                new double[] {0, 1}, new double[] {0, 0}));
        assertThat(ShapefileWriter.signedArea(ccw)).isPositive();
        byte[] rec = ShapefileWriter.shapeRecord(ShapefileWriter.POLYGON, new ObjectMapper().valueToTree(
                Map.of("type", "Polygon", "coordinates", List.of(List.of(List.of(0, 0), List.of(1, 0), List.of(1, 1),
                        List.of(0, 1), List.of(0, 0))))));
        ByteBuffer b = ByteBuffer.wrap(rec).order(ByteOrder.LITTLE_ENDIAN);
        int numParts = b.getInt(36);
        int pointsStart = 44 + 4 * numParts;
        List<double[]> written = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            written.add(new double[] {b.getDouble(pointsStart + 16 * i), b.getDouble(pointsStart + 16 * i + 8)});
        }
        assertThat(ShapefileWriter.signedArea(written)).isNegative();
    }
}
