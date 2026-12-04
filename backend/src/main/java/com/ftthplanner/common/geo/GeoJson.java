package com.ftthplanner.common.geo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.ftthplanner.common.error.BadRequestException;
import org.locationtech.jts.geom.Coordinate;
import org.locationtech.jts.geom.Geometry;
import org.locationtech.jts.geom.GeometryFactory;
import org.locationtech.jts.geom.LineString;
import org.locationtech.jts.geom.LinearRing;
import org.locationtech.jts.geom.Point;
import org.locationtech.jts.geom.Polygon;
import org.locationtech.jts.geom.PrecisionModel;

/**
 * Minimal GeoJSON (RFC 7946) geometry reader/writer for EPSG:4326: Point, LineString, Polygon.
 * Input is validated (ranges, ring closure, topology) and rejected with 400 rather than reaching the DB.
 */
public final class GeoJson {

    public static final int SRID = 4326;
    private static final GeometryFactory FACTORY = new GeometryFactory(new PrecisionModel(), SRID);
    private static final JsonNodeFactory NODES = JsonNodeFactory.instance;

    private GeoJson() {}

    // ------------------------------------------------------------------ read

    public static <T extends Geometry> T read(JsonNode node, Class<T> expected, String field) {
        Geometry g = read(node, field);
        if (!expected.isInstance(g)) {
            throw new BadRequestException(field + " must be a GeoJSON " + expected.getSimpleName());
        }
        return expected.cast(g);
    }

    public static Geometry read(JsonNode node, String field) {
        if (node == null || !node.isObject()) {
            throw new BadRequestException(field + " must be a GeoJSON geometry object");
        }
        String type = node.path("type").asText("");
        JsonNode coords = node.get("coordinates");
        if (coords == null || !coords.isArray()) {
            throw new BadRequestException(field + ".coordinates is missing");
        }
        Geometry g = switch (type) {
            case "Point" -> FACTORY.createPoint(coordinate(coords, field));
            case "LineString" -> {
                Coordinate[] c = coordinates(coords, field);
                if (c.length < 2) {
                    throw new BadRequestException(field + ": a LineString needs at least 2 positions");
                }
                yield FACTORY.createLineString(c);
            }
            case "Polygon" -> polygon(coords, field);
            default -> throw new BadRequestException(field + ": unsupported geometry type '" + type + "'");
        };
        if (!g.isValid()) {
            throw new BadRequestException(field + " is not a valid geometry (e.g. self-intersecting polygon)");
        }
        return g;
    }

    private static Polygon polygon(JsonNode rings, String field) {
        if (rings.isEmpty()) {
            throw new BadRequestException(field + ": a Polygon needs an outer ring");
        }
        LinearRing shell = ring(rings.get(0), field);
        LinearRing[] holes = new LinearRing[rings.size() - 1];
        for (int i = 1; i < rings.size(); i++) {
            holes[i - 1] = ring(rings.get(i), field);
        }
        return FACTORY.createPolygon(shell, holes);
    }

    private static LinearRing ring(JsonNode node, String field) {
        Coordinate[] c = coordinates(node, field);
        if (c.length < 4) {
            throw new BadRequestException(field + ": a polygon ring needs at least 4 positions");
        }
        if (!c[0].equals2D(c[c.length - 1])) {
            throw new BadRequestException(field + ": a polygon ring must be closed (first position = last)");
        }
        return FACTORY.createLinearRing(c);
    }

    private static Coordinate[] coordinates(JsonNode node, String field) {
        if (node == null || !node.isArray()) {
            throw new BadRequestException(field + ": expected an array of positions");
        }
        Coordinate[] out = new Coordinate[node.size()];
        for (int i = 0; i < node.size(); i++) {
            out[i] = coordinate(node.get(i), field);
        }
        return out;
    }

    private static Coordinate coordinate(JsonNode pos, String field) {
        if (pos == null || !pos.isArray() || pos.size() < 2 || !pos.get(0).isNumber() || !pos.get(1).isNumber()) {
            throw new BadRequestException(field + ": a position must be [longitude, latitude]");
        }
        double lon = pos.get(0).asDouble();
        double lat = pos.get(1).asDouble();
        if (!Double.isFinite(lon) || !Double.isFinite(lat) || lon < -180 || lon > 180 || lat < -90 || lat > 90) {
            throw new BadRequestException(field + ": position out of range (lon -180..180, lat -90..90)");
        }
        return new Coordinate(lon, lat);
    }

    // ------------------------------------------------------------------ write

    public static ObjectNode write(Geometry g) {
        if (g == null) {
            return null;
        }
        ObjectNode node = NODES.objectNode();
        node.put("type", g.getGeometryType());
        switch (g) {
            case Point p -> node.set("coordinates", position(p.getCoordinate()));
            case LineString l -> node.set("coordinates", positions(l.getCoordinates()));
            case Polygon p -> {
                ArrayNode rings = NODES.arrayNode();
                rings.add(positions(p.getExteriorRing().getCoordinates()));
                for (int i = 0; i < p.getNumInteriorRing(); i++) {
                    rings.add(positions(p.getInteriorRingN(i).getCoordinates()));
                }
                node.set("coordinates", rings);
            }
            default -> throw new IllegalArgumentException("Unsupported geometry " + g.getGeometryType());
        }
        return node;
    }

    private static ArrayNode positions(Coordinate[] coords) {
        ArrayNode arr = NODES.arrayNode();
        for (Coordinate c : coords) {
            arr.add(position(c));
        }
        return arr;
    }

    private static ArrayNode position(Coordinate c) {
        return NODES.arrayNode().add(c.getX()).add(c.getY());
    }
}
