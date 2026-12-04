package com.ftthplanner.network.io;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.common.error.BadRequestException;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Reads GeoJSON, KML and KMZ into simple features: one Point / LineString / Polygon each
 * (Multi* geometries are split). Coordinates are taken as WGS84 lon/lat, as both formats require.
 */
public final class FeatureReader {

    /** @param index position in the source file (1-based), for error messages */
    public record RawFeature(int index, JsonNode geometry, ObjectNode properties) {}

    public enum Format {
        GEOJSON,
        KML,
        KMZ;

        public static Format fromFileName(String name) {
            String n = name == null ? "" : name.toLowerCase(Locale.ROOT);
            if (n.endsWith(".geojson") || n.endsWith(".json")) {
                return GEOJSON;
            }
            if (n.endsWith(".kml")) {
                return KML;
            }
            if (n.endsWith(".kmz")) {
                return KMZ;
            }
            throw new BadRequestException("Unsupported file type. Use .geojson, .json, .kml or .kmz.");
        }
    }

    static final long MAX_KML_BYTES = 50L * 1024 * 1024;
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private FeatureReader() {}

    public static List<RawFeature> read(byte[] data, Format format, ObjectMapper json) {
        return switch (format) {
            case GEOJSON -> geoJson(data, json);
            case KML -> kml(data);
            case KMZ -> kml(unzipKml(data));
        };
    }

    // ------------------------------------------------------------------ GeoJSON

    static List<RawFeature> geoJson(byte[] data, ObjectMapper json) {
        JsonNode root;
        try {
            root = json.readTree(data);
        } catch (IOException e) {
            throw new BadRequestException("The file is not valid JSON.");
        }
        List<JsonNode> features = new ArrayList<>();
        switch (root.path("type").asText()) {
            case "FeatureCollection" -> root.path("features").forEach(features::add);
            case "Feature" -> features.add(root);
            case "Point", "LineString", "Polygon", "MultiPoint", "MultiLineString", "MultiPolygon", "GeometryCollection" ->
                features.add(NODES.objectNode().put("type", "Feature").<ObjectNode>set("geometry", root));
            default -> throw new BadRequestException("Expected a GeoJSON FeatureCollection, Feature or geometry.");
        }
        List<RawFeature> out = new ArrayList<>();
        int index = 0;
        for (JsonNode f : features) {
            index++;
            ObjectNode props = f.path("properties").isObject() ? (ObjectNode) f.get("properties").deepCopy() : NODES.objectNode();
            for (JsonNode g : explode(f.path("geometry"))) {
                out.add(new RawFeature(index, g, props));
            }
            if (f.path("geometry").isMissingNode() || f.path("geometry").isNull()) {
                out.add(new RawFeature(index, NODES.nullNode(), props)); // reported as an error later
            }
        }
        return out;
    }

    /** Splits Multi* / GeometryCollection into simple geometries. */
    static List<JsonNode> explode(JsonNode g) {
        List<JsonNode> out = new ArrayList<>();
        if (g == null || !g.isObject()) {
            return out;
        }
        String single = switch (g.path("type").asText()) {
            case "MultiPoint" -> "Point";
            case "MultiLineString" -> "LineString";
            case "MultiPolygon" -> "Polygon";
            default -> null;
        };
        if (single != null) {
            for (JsonNode part : g.path("coordinates")) {
                out.add(NODES.objectNode().put("type", single).set("coordinates", part));
            }
        } else if ("GeometryCollection".equals(g.path("type").asText())) {
            g.path("geometries").forEach(child -> out.addAll(explode(child)));
        } else {
            out.add(g);
        }
        return out;
    }

    // ------------------------------------------------------------------ KML

    static List<RawFeature> kml(byte[] data) {
        Document doc = parseSecurely(data);
        NodeList placemarks = doc.getElementsByTagNameNS("*", "Placemark");
        List<RawFeature> out = new ArrayList<>();
        for (int i = 0; i < placemarks.getLength(); i++) {
            Element pm = (Element) placemarks.item(i);
            ObjectNode props = NODES.objectNode();
            String name = childText(pm, "name");
            if (name != null && !name.isBlank()) {
                props.put("name", name.trim());
            }
            String description = childText(pm, "description");
            if (description != null && !description.isBlank()) {
                props.put("notes", description.trim());
            }
            // <ExtendedData><Data name="x"><value>…</value></Data> and <SchemaData><SimpleData name="x">…
            for (Element dataEl : descendants(pm, "Data")) {
                String value = childText(dataEl, "value");
                if (value != null) {
                    props.put(dataEl.getAttribute("name"), value.trim());
                }
            }
            for (Element sd : descendants(pm, "SimpleData")) {
                props.put(sd.getAttribute("name"), sd.getTextContent().trim());
            }
            for (JsonNode g : kmlGeometries(pm)) {
                out.add(new RawFeature(i + 1, g, props));
            }
        }
        return out;
    }

    private static List<JsonNode> kmlGeometries(Element pm) {
        List<JsonNode> out = new ArrayList<>();
        for (Element p : descendants(pm, "Point")) {
            List<ArrayNode> c = coordinates(childText(p, "coordinates"));
            if (!c.isEmpty()) {
                out.add(NODES.objectNode().put("type", "Point").set("coordinates", c.get(0)));
            }
        }
        for (Element l : descendants(pm, "LineString")) {
            ArrayNode coords = NODES.arrayNode();
            coordinates(childText(l, "coordinates")).forEach(coords::add);
            out.add(NODES.objectNode().put("type", "LineString").set("coordinates", coords));
        }
        for (Element poly : descendants(pm, "Polygon")) {
            ArrayNode rings = NODES.arrayNode();
            for (String boundary : List.of("outerBoundaryIs", "innerBoundaryIs")) {
                for (Element b : descendants(poly, boundary)) {
                    ArrayNode ring = NODES.arrayNode();
                    coordinates(descendants(b, "coordinates").stream().findFirst().map(Node::getTextContent).orElse(""))
                            .forEach(ring::add);
                    rings.add(ring);
                }
            }
            out.add(NODES.objectNode().put("type", "Polygon").set("coordinates", rings));
        }
        return out;
    }

    /** "lon,lat[,alt] lon,lat[,alt] …" */
    private static List<ArrayNode> coordinates(String text) {
        List<ArrayNode> out = new ArrayList<>();
        if (text == null) {
            return out;
        }
        for (String tuple : text.trim().split("\\s+")) {
            if (tuple.isBlank()) {
                continue;
            }
            String[] parts = tuple.split(",");
            if (parts.length < 2) {
                throw new BadRequestException("Invalid KML coordinates: '" + tuple + "'");
            }
            try {
                out.add(NODES.arrayNode().add(Double.parseDouble(parts[0])).add(Double.parseDouble(parts[1])));
            } catch (NumberFormatException e) {
                throw new BadRequestException("Invalid KML coordinates: '" + tuple + "'");
            }
        }
        return out;
    }

    /** XXE-safe parsing: no DOCTYPE, no external entities or DTDs, no XInclude. */
    static Document parseSecurely(byte[] data) {
        try {
            DocumentBuilderFactory f = DocumentBuilderFactory.newInstance();
            f.setNamespaceAware(true);
            f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            f.setFeature("http://xml.org/sax/features/external-general-entities", false);
            f.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            f.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            f.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            f.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            f.setXIncludeAware(false);
            f.setExpandEntityReferences(false);
            DocumentBuilder b = f.newDocumentBuilder();
            b.setErrorHandler(null);
            return b.parse(new ByteArrayInputStream(data));
        } catch (SAXException e) {
            throw new BadRequestException("The file is not valid KML (or contains a DOCTYPE, which is not allowed).");
        } catch (ParserConfigurationException | IOException e) {
            throw new IllegalStateException("KML parser setup failed", e);
        }
    }

    /** First .kml in the archive (doc.kml preferred), bounded in size against zip bombs. */
    static byte[] unzipKml(byte[] kmz) {
        byte[] first = null;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(kmz))) {
            ZipEntry e;
            int entries = 0;
            while ((e = zip.getNextEntry()) != null) {
                if (++entries > 1000) {
                    throw new BadRequestException("The KMZ has too many entries.");
                }
                String name = e.getName().toLowerCase(Locale.ROOT);
                if (!e.isDirectory() && name.endsWith(".kml")) {
                    byte[] bytes = readBounded(zip, MAX_KML_BYTES);
                    if (name.equals("doc.kml") || name.endsWith("/doc.kml")) {
                        return bytes;
                    }
                    if (first == null) {
                        first = bytes;
                    }
                }
            }
        } catch (IOException e) {
            throw new BadRequestException("The file is not a valid KMZ archive.");
        }
        if (first == null) {
            throw new BadRequestException("The KMZ contains no .kml file.");
        }
        return first;
    }

    private static byte[] readBounded(InputStream in, long max) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > max) {
                throw new BadRequestException("The KML inside the KMZ is too large.");
            }
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static List<Element> descendants(Element parent, String localName) {
        NodeList list = parent.getElementsByTagNameNS("*", localName);
        List<Element> out = new ArrayList<>(list.getLength());
        for (int i = 0; i < list.getLength(); i++) {
            out.add((Element) list.item(i));
        }
        return out;
    }

    private static String childText(Element parent, String localName) {
        for (Node n = parent.getFirstChild(); n != null; n = n.getNextSibling()) {
            if (n instanceof Element el && localName.equals(el.getLocalName())) {
                return el.getTextContent();
            }
        }
        return null;
    }
}
