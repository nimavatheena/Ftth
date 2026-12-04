package com.ftthplanner.network.io;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.audit.AuditAction;
import com.ftthplanner.audit.AuditEntry;
import com.ftthplanner.audit.AuditService;
import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.network.FeatureService;
import com.ftthplanner.network.FeatureService.ImportItem;
import com.ftthplanner.network.Layer;
import com.ftthplanner.network.io.FeatureReader.Format;
import com.ftthplanner.network.io.FeatureReader.RawFeature;
import com.ftthplanner.network.io.ImportReport.ImportError;
import com.ftthplanner.network.io.ShapefileWriter.Field;
import com.ftthplanner.project.Project;
import com.ftthplanner.project.ProjectRepository;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Project network import (GeoJSON / KML / KMZ) and export (GeoJSON / KML / Shapefile). */
@Service
public class ImportExportService {

    public enum ExportFormat {
        GEOJSON("geojson", "application/geo+json"),
        KML("kml", "application/vnd.google-earth.kml+xml"),
        SHAPEFILE("zip", "application/zip");

        public final String extension;
        public final String mediaType;

        ExportFormat(String extension, String mediaType) {
            this.extension = extension;
            this.mediaType = mediaType;
        }
    }

    public record ExportFile(String fileName, String mediaType, byte[] content) {}

    /**
     * Defaults for features that don't say what they are.
     *
     * @param defaultLineLayer "cables" or "ducts": where plain LineStrings go
     */
    public record ImportOptions(boolean dryRun, String defaultAssetType, String defaultLineLayer,
            String defaultCableType, String defaultDuctType, String defaultZoneType) {}

    static final int MAX_IMPORT_FEATURES = 50_000;

    /** Values that belong to another project/system and must not be imported. */
    private static final Set<String> DROP_KEYS = Set.of("id", "layer", "version", "updatedAt", "lengthM", "areaM2",
            "homesPassed", "fromAssetId", "toAssetId", "parentAssetId");
    private static final Set<String> ENUM_KEYS = Set.of("assetType", "cableType", "ductType", "zoneType", "status",
            "installation");
    private static final Map<String, Layer> TYPE_KEYS = Map.of("assetType", Layer.ASSETS, "cableType", Layer.CABLES,
            "ductType", Layer.DUCTS, "zoneType", Layer.ZONES);

    private final FeatureService features;
    private final ProjectRepository projects;
    private final AuditService audit;
    private final ObjectMapper json;

    public ImportExportService(FeatureService features, ProjectRepository projects, AuditService audit, ObjectMapper json) {
        this.features = features;
        this.projects = projects;
        this.audit = audit;
        this.json = json;
    }

    // ------------------------------------------------------------------ export

    @Transactional
    public ExportFile export(AuthUser user, UUID projectId, ExportFormat format) {
        Project project = projects.findByIdAndOrganizationId(projectId, user.organizationId())
                .orElseThrow(() -> new NotFoundException("Project", projectId));
        List<ObjectNode> all = features.allFeatures(user, projectId);
        byte[] content = switch (format) {
            case GEOJSON -> geoJson(project.getName(), all);
            case KML -> KmlWriter.write(project.getName(), all);
            case SHAPEFILE -> shapefile(all);
        };
        audit.record(new AuditEntry(AuditAction.EXPORT, "PROJECT", projectId, user.organizationId(), user.id(),
                user.email(), projectId, "Exported " + all.size() + " features as " + format.name(), null));
        return new ExportFile(slug(project.getName()) + "." + format.extension, format.mediaType, content);
    }

    private byte[] geoJson(String name, List<ObjectNode> all) {
        ObjectNode fc = json.createObjectNode();
        fc.put("type", "FeatureCollection");
        fc.put("name", name);
        ArrayNode arr = fc.putArray("features");
        all.forEach(arr::add);
        try {
            return json.writeValueAsBytes(fc);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static byte[] shapefile(List<ObjectNode> all) {
        List<Field> common = List.of(
                new Field("ID", 'C', 36, 0, "id"),
                new Field("CODE", 'C', 50, 0, "code"),
                new Field("NAME", 'C', 150, 0, "name"),
                new Field("STATUS", 'C', 20, 0, "status"),
                new Field("NOTES", 'C', 254, 0, "notes"));
        try {
            return ShapefileWriter.zip(List.of(
                    layer(all, "assets", ShapefileWriter.POINT, common, List.of(
                            new Field("TYPE", 'C', 20, 0, "assetType"),
                            new Field("CAPACITY", 'N', 10, 0, "capacity"),
                            new Field("SPLIT_RAT", 'C', 6, 0, "splitterRatio"),
                            new Field("HOMES", 'N', 10, 0, "homesCount"),
                            new Field("ADDRESS", 'C', 254, 0, "address"),
                            new Field("PARENT_ID", 'C', 36, 0, "parentAssetId"))),
                    layer(all, "cables", ShapefileWriter.POLYLINE, common, List.of(
                            new Field("TYPE", 'C', 20, 0, "cableType"),
                            new Field("CORES", 'N', 10, 0, "coreCount"),
                            new Field("FIBER", 'C', 20, 0, "fiberType"),
                            new Field("INSTALL", 'C', 20, 0, "installation"),
                            new Field("SLACK_M", 'N', 12, 2, "slackM"),
                            new Field("LENGTH_M", 'N', 14, 2, "lengthM"),
                            new Field("FROM_ID", 'C', 36, 0, "fromAssetId"),
                            new Field("TO_ID", 'C', 36, 0, "toAssetId"))),
                    layer(all, "ducts", ShapefileWriter.POLYLINE, common, List.of(
                            new Field("TYPE", 'C', 20, 0, "ductType"),
                            new Field("DIAM_MM", 'N', 10, 0, "diameterMm"),
                            new Field("SUBDUCTS", 'N', 10, 0, "subDuctCount"),
                            new Field("MATERIAL", 'C', 30, 0, "material"),
                            new Field("DEPTH_M", 'N', 8, 2, "depthM"),
                            new Field("LENGTH_M", 'N', 14, 2, "lengthM"))),
                    layer(all, "zones", ShapefileWriter.POLYGON, common, List.of(
                            new Field("TYPE", 'C', 20, 0, "zoneType"),
                            new Field("HOMES_PASS", 'N', 10, 0, "homesPassed"),
                            new Field("AREA_M2", 'N', 16, 2, "areaM2")))));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ShapefileWriter.Layer layer(List<ObjectNode> all, String name, int shapeType, List<Field> common,
            List<Field> specific) {
        List<Field> fields = new ArrayList<>(common);
        fields.addAll(1, specific.subList(0, 1)); // TYPE right after ID
        fields.addAll(specific.subList(1, specific.size()));
        List<ObjectNode> inLayer = all.stream().filter(f -> name.equals(f.path("properties").path("layer").asText())).toList();
        return new ShapefileWriter.Layer(name, shapeType, fields, inLayer);
    }

    // ------------------------------------------------------------------ import

    public ImportReport importFile(AuthUser user, UUID projectId, String fileName, byte[] data, ImportOptions opts) {
        Format format = Format.fromFileName(fileName);
        List<RawFeature> raws = FeatureReader.read(data, format, json);
        if (raws.size() > MAX_IMPORT_FEATURES) {
            throw new BadRequestException("Too many features (" + raws.size() + "); the limit is " + MAX_IMPORT_FEATURES + ".");
        }
        List<ImportItem> items = new ArrayList<>();
        List<ImportError> errors = new ArrayList<>();
        for (RawFeature raw : raws) {
            ObjectNode props = raw.properties().deepCopy();
            String name = props.hasNonNull("name") ? props.get("name").asText()
                    : props.hasNonNull("code") ? props.get("code").asText() : null;
            try {
                Layer layer = resolveLayer(raw, props, opts);
                normalize(props, layer, opts);
                items.add(new ImportItem(raw.index(), name, layer, raw.geometry(), props));
            } catch (BadRequestException e) {
                errors.add(new ImportError(raw.index(), name, e.getMessage()));
            }
        }
        return features.importFeatures(user, projectId, format.name(), raws.size(), items, errors, opts.dryRun());
    }

    /** Explicit {@code layer} property, else the type key present, else the geometry type + defaults. */
    static Layer resolveLayer(RawFeature raw, ObjectNode props, ImportOptions opts) {
        JsonNode g = raw.geometry();
        if (g == null || !g.isObject()) {
            throw new BadRequestException("Feature has no geometry.");
        }
        String geomType = g.path("type").asText();
        Layer layer = null;
        if (props.hasNonNull("layer")) {
            try {
                layer = Layer.fromPath(props.get("layer").asText().trim().toLowerCase(Locale.ROOT));
            } catch (NotFoundException e) {
                throw new BadRequestException("Unknown layer '" + props.get("layer").asText() + "'.");
            }
        } else {
            for (var e : TYPE_KEYS.entrySet()) {
                if (props.hasNonNull(e.getKey())) {
                    layer = e.getValue();
                }
            }
        }
        if (layer == null) {
            layer = switch (geomType) {
                case "Point" -> Layer.ASSETS;
                case "LineString" -> "ducts".equalsIgnoreCase(opts.defaultLineLayer()) ? Layer.DUCTS : Layer.CABLES;
                case "Polygon" -> Layer.ZONES;
                default -> throw new BadRequestException("Unsupported geometry type '" + geomType + "'.");
            };
        }
        String expected = switch (layer) {
            case ASSETS -> "Point";
            case CABLES, DUCTS -> "LineString";
            case ZONES -> "Polygon";
        };
        if (!expected.equals(geomType)) {
            throw new BadRequestException("A " + geomType + " can't go on the " + layer.path() + " layer (needs a "
                    + expected + ").");
        }
        return layer;
    }

    /** Upper-cases enum values ("feeder" → FEEDER, "under construction" → UNDER_CONSTRUCTION), fills defaults. */
    static void normalize(ObjectNode props, Layer layer, ImportOptions opts) {
        DROP_KEYS.forEach(props::remove);
        for (String key : ENUM_KEYS) {
            if (props.hasNonNull(key) && props.get(key).isTextual()) {
                String v = props.get(key).asText().trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
                if (v.isEmpty()) {
                    props.remove(key);
                } else {
                    props.put(key, v);
                }
            }
        }
        String typeKey = switch (layer) {
            case ASSETS -> "assetType";
            case CABLES -> "cableType";
            case DUCTS -> "ductType";
            case ZONES -> "zoneType";
        };
        String fallback = switch (layer) {
            case ASSETS -> opts.defaultAssetType();
            case CABLES -> opts.defaultCableType();
            case DUCTS -> opts.defaultDuctType();
            case ZONES -> opts.defaultZoneType();
        };
        if (!props.hasNonNull(typeKey) && fallback != null && !fallback.isBlank()) {
            props.put(typeKey, fallback.trim().toUpperCase(Locale.ROOT));
        }
    }

    static String slug(String name) {
        String ascii = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        String s = ascii.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
        s = new String(s.getBytes(StandardCharsets.US_ASCII), StandardCharsets.US_ASCII);
        return s.isEmpty() ? "network" : s.length() > 60 ? s.substring(0, 60) : s;
    }
}
