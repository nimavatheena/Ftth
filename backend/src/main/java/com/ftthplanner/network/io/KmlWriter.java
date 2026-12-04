package com.ftthplanner.network.io;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;

/**
 * Writes GeoJSON features (EPSG:4326) as KML 2.2: one folder per layer, every property in
 * ExtendedData so the file can be re-imported without loss. StAX handles all escaping.
 */
public final class KmlWriter {

    private static final String NS = "http://www.opengis.net/kml/2.2";
    /** KML colours are aabbggrr. Same hues as the map. */
    private static final Map<String, String> LAYER_STYLES = new LinkedHashMap<>();

    static {
        LAYER_STYLES.put("zones", "ffe24c6a");
        LAYER_STYLES.put("ducts", "ff7f88a1");
        LAYER_STYLES.put("cables", "ffe07d25");
        LAYER_STYLES.put("assets", "ff3072f4");
    }

    private KmlWriter() {}

    public static byte[] write(String documentName, List<ObjectNode> features) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            XMLStreamWriter w = XMLOutputFactory.newInstance().createXMLStreamWriter(out, "UTF-8");
            w.writeStartDocument("UTF-8", "1.0");
            w.writeStartElement("kml");
            w.writeDefaultNamespace(NS);
            w.writeStartElement("Document");
            text(w, "name", documentName);
            for (var e : LAYER_STYLES.entrySet()) {
                w.writeStartElement("Style");
                w.writeAttribute("id", e.getKey());
                w.writeStartElement("LineStyle");
                text(w, "color", e.getValue());
                text(w, "width", "2");
                w.writeEndElement();
                w.writeStartElement("PolyStyle");
                text(w, "color", "33" + e.getValue().substring(2));
                w.writeEndElement();
                w.writeStartElement("IconStyle");
                text(w, "color", e.getValue());
                w.writeEndElement();
                w.writeEndElement();
            }
            for (String layer : LAYER_STYLES.keySet()) {
                List<ObjectNode> inLayer = features.stream()
                        .filter(f -> layer.equals(f.path("properties").path("layer").asText()))
                        .toList();
                if (inLayer.isEmpty()) {
                    continue;
                }
                w.writeStartElement("Folder");
                text(w, "name", layer);
                for (ObjectNode f : inLayer) {
                    placemark(w, f, layer);
                }
                w.writeEndElement();
            }
            w.writeEndElement(); // Document
            w.writeEndElement(); // kml
            w.writeEndDocument();
            w.close();
            return out.toByteArray();
        } catch (XMLStreamException e) {
            throw new IllegalStateException("KML export failed", e);
        }
    }

    private static void placemark(XMLStreamWriter w, ObjectNode f, String layer) throws XMLStreamException {
        JsonNode p = f.path("properties");
        w.writeStartElement("Placemark");
        w.writeAttribute("id", f.path("id").asText());
        String name = !p.path("name").isNull() && p.hasNonNull("name") ? p.get("name").asText()
                : p.hasNonNull("code") ? p.get("code").asText() : null;
        if (name != null) {
            text(w, "name", name);
        }
        text(w, "styleUrl", "#" + layer);
        w.writeStartElement("ExtendedData");
        for (Map.Entry<String, JsonNode> e : p.properties()) {
            if (e.getValue().isNull() || e.getValue().isContainerNode()) {
                continue;
            }
            w.writeStartElement("Data");
            w.writeAttribute("name", e.getKey());
            text(w, "value", e.getValue().asText());
            w.writeEndElement();
        }
        w.writeEndElement();
        geometry(w, f.path("geometry"));
        w.writeEndElement();
    }

    private static void geometry(XMLStreamWriter w, JsonNode g) throws XMLStreamException {
        JsonNode c = g.path("coordinates");
        switch (g.path("type").asText()) {
            case "Point" -> {
                w.writeStartElement("Point");
                text(w, "coordinates", pos(c));
                w.writeEndElement();
            }
            case "LineString" -> {
                w.writeStartElement("LineString");
                text(w, "tessellate", "1");
                text(w, "coordinates", positions(c));
                w.writeEndElement();
            }
            case "Polygon" -> {
                w.writeStartElement("Polygon");
                for (int i = 0; i < c.size(); i++) {
                    w.writeStartElement(i == 0 ? "outerBoundaryIs" : "innerBoundaryIs");
                    w.writeStartElement("LinearRing");
                    text(w, "coordinates", positions(c.get(i)));
                    w.writeEndElement();
                    w.writeEndElement();
                }
                w.writeEndElement();
            }
            default -> { }
        }
    }

    private static String positions(JsonNode list) {
        StringBuilder sb = new StringBuilder();
        for (JsonNode p : list) {
            if (!sb.isEmpty()) {
                sb.append(' ');
            }
            sb.append(pos(p));
        }
        return sb.toString();
    }

    private static String pos(JsonNode p) {
        return p.get(0).asText() + "," + p.get(1).asText();
    }

    private static void text(XMLStreamWriter w, String element, String value) throws XMLStreamException {
        w.writeStartElement(element);
        w.writeCharacters(value);
        w.writeEndElement();
    }
}
