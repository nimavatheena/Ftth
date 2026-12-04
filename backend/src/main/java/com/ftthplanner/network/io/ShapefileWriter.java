package com.ftthplanner.network.io;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Minimal ESRI Shapefile writer (Point / PolyLine / Polygon, WGS84) producing one zip with a
 * .shp/.shx/.dbf/.prj/.cpg set per layer. No external GIS library needed. Text is UTF-8 (.cpg).
 */
public final class ShapefileWriter {

    /** A DBF column: name ≤ 10 ASCII chars, type C (text) or N (number). */
    public record Field(String name, char type, int length, int decimals, String property) {}

    /** One layer to write. All features must have the same geometry type. */
    public record Layer(String fileName, int shapeType, List<Field> fields, List<ObjectNode> features) {}

    public static final int POINT = 1;
    public static final int POLYLINE = 3;
    public static final int POLYGON = 5;

    static final String WGS84_PRJ = "GEOGCS[\"GCS_WGS_1984\",DATUM[\"D_WGS_1984\",SPHEROID[\"WGS_1984\",6378137.0,"
            + "298.257223563]],PRIMEM[\"Greenwich\",0.0],UNIT[\"Degree\",0.0174532925199433]]";

    private ShapefileWriter() {}

    public static byte[] zip(List<Layer> layers) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
            for (Layer layer : layers) {
                if (layer.features().isEmpty()) {
                    continue;
                }
                List<byte[]> records = layer.features().stream().map(f -> shapeRecord(layer.shapeType(), f.path("geometry"))).toList();
                double[] bbox = bbox(layer.features());
                put(zip, layer.fileName() + ".shp", shp(layer.shapeType(), records, bbox));
                put(zip, layer.fileName() + ".shx", shx(layer.shapeType(), records, bbox));
                put(zip, layer.fileName() + ".dbf", dbf(layer.fields(), layer.features()));
                put(zip, layer.fileName() + ".prj", WGS84_PRJ.getBytes(StandardCharsets.US_ASCII));
                put(zip, layer.fileName() + ".cpg", "UTF-8".getBytes(StandardCharsets.US_ASCII));
            }
        }
        return bytes.toByteArray();
    }

    // ------------------------------------------------------------------ .shp / .shx

    static byte[] shp(int shapeType, List<byte[]> records, double[] bbox) {
        int length = 100 + records.stream().mapToInt(r -> 8 + r.length).sum();
        ByteBuffer b = header(shapeType, length, bbox);
        int n = 1;
        for (byte[] r : records) {
            b.order(ByteOrder.BIG_ENDIAN).putInt(n++).putInt(r.length / 2);
            b.put(r);
        }
        return b.array();
    }

    static byte[] shx(int shapeType, List<byte[]> records, double[] bbox) {
        ByteBuffer b = header(shapeType, 100 + 8 * records.size(), bbox);
        int offset = 100;
        for (byte[] r : records) {
            b.order(ByteOrder.BIG_ENDIAN).putInt(offset / 2).putInt(r.length / 2);
            offset += 8 + r.length;
        }
        return b.array();
    }

    private static ByteBuffer header(int shapeType, int fileLengthBytes, double[] bbox) {
        ByteBuffer b = ByteBuffer.allocate(fileLengthBytes);
        b.order(ByteOrder.BIG_ENDIAN).putInt(9994).putInt(0).putInt(0).putInt(0).putInt(0).putInt(0)
                .putInt(fileLengthBytes / 2);
        b.order(ByteOrder.LITTLE_ENDIAN).putInt(1000).putInt(shapeType)
                .putDouble(bbox[0]).putDouble(bbox[1]).putDouble(bbox[2]).putDouble(bbox[3])
                .putDouble(0).putDouble(0).putDouble(0).putDouble(0);
        return b;
    }

    static byte[] shapeRecord(int shapeType, JsonNode geometry) {
        JsonNode c = geometry.path("coordinates");
        if (shapeType == POINT) {
            return ByteBuffer.allocate(20).order(ByteOrder.LITTLE_ENDIAN)
                    .putInt(POINT).putDouble(c.get(0).asDouble()).putDouble(c.get(1).asDouble()).array();
        }
        List<List<double[]>> parts = new ArrayList<>();
        if (shapeType == POLYLINE) {
            parts.add(points(c));
        } else {
            // Shapefile: outer ring clockwise, holes counter-clockwise (opposite of GeoJSON RFC 7946).
            for (int i = 0; i < c.size(); i++) {
                List<double[]> ring = points(c.get(i));
                boolean clockwise = signedArea(ring) < 0;
                if ((i == 0) != clockwise) {
                    java.util.Collections.reverse(ring);
                }
                parts.add(ring);
            }
        }
        int numPoints = parts.stream().mapToInt(List::size).sum();
        ByteBuffer b = ByteBuffer.allocate(44 + 4 * parts.size() + 16 * numPoints).order(ByteOrder.LITTLE_ENDIAN);
        double[] box = box(parts);
        b.putInt(shapeType).putDouble(box[0]).putDouble(box[1]).putDouble(box[2]).putDouble(box[3])
                .putInt(parts.size()).putInt(numPoints);
        int start = 0;
        for (List<double[]> part : parts) {
            b.putInt(start);
            start += part.size();
        }
        for (List<double[]> part : parts) {
            for (double[] p : part) {
                b.putDouble(p[0]).putDouble(p[1]);
            }
        }
        return b.array();
    }

    // ------------------------------------------------------------------ .dbf (dBase III)

    static byte[] dbf(List<Field> fields, List<ObjectNode> features) {
        int headerLength = 32 + 32 * fields.size() + 1;
        int recordLength = 1 + fields.stream().mapToInt(Field::length).sum();
        ByteBuffer b = ByteBuffer.allocate(headerLength + recordLength * features.size() + 1).order(ByteOrder.LITTLE_ENDIAN);
        LocalDate d = LocalDate.now();
        b.put((byte) 0x03).put((byte) (d.getYear() - 1900)).put((byte) d.getMonthValue()).put((byte) d.getDayOfMonth())
                .putInt(features.size()).putShort((short) headerLength).putShort((short) recordLength);
        b.put(new byte[20]);
        for (Field f : fields) {
            byte[] name = new byte[11];
            byte[] ascii = f.name().getBytes(StandardCharsets.US_ASCII);
            System.arraycopy(ascii, 0, name, 0, Math.min(10, ascii.length));
            b.put(name).put((byte) f.type()).put(new byte[4]).put((byte) f.length()).put((byte) f.decimals()).put(new byte[14]);
        }
        b.put((byte) 0x0D);
        for (ObjectNode feature : features) {
            b.put((byte) ' ');
            for (Field f : fields) {
                b.put(cell(f, value(feature, f.property())));
            }
        }
        b.put((byte) 0x1A);
        return b.array();
    }

    private static JsonNode value(ObjectNode feature, String property) {
        return "id".equals(property) ? feature.path("id") : feature.path("properties").path(property);
    }

    private static byte[] cell(Field f, JsonNode v) {
        byte[] out = new byte[f.length()];
        java.util.Arrays.fill(out, (byte) ' ');
        if (v == null || v.isMissingNode() || v.isNull()) {
            return out;
        }
        if (f.type() == 'N') {
            String s = v.isNumber()
                    ? String.format(Locale.ROOT, "%." + f.decimals() + "f", v.asDouble())
                    : v.asText();
            byte[] ascii = s.getBytes(StandardCharsets.US_ASCII);
            if (ascii.length <= f.length()) {
                System.arraycopy(ascii, 0, out, f.length() - ascii.length, ascii.length); // right-aligned
            }
            return out;
        }
        byte[] utf8 = truncateUtf8(v.asText(), f.length());
        System.arraycopy(utf8, 0, out, 0, utf8.length);
        return out;
    }

    /** Truncates to at most maxBytes without splitting a multi-byte character. */
    static byte[] truncateUtf8(String s, int maxBytes) {
        byte[] all = s.getBytes(StandardCharsets.UTF_8);
        if (all.length <= maxBytes) {
            return all;
        }
        int end = maxBytes;
        while (end > 0 && (all[end] & 0xC0) == 0x80) {
            end--; // don't cut inside a code point
        }
        return java.util.Arrays.copyOf(all, end);
    }

    // ------------------------------------------------------------------ geometry helpers

    private static List<double[]> points(JsonNode list) {
        List<double[]> out = new ArrayList<>();
        list.forEach(p -> out.add(new double[] {p.get(0).asDouble(), p.get(1).asDouble()}));
        return out;
    }

    /** Shoelace formula: positive for counter-clockwise rings. */
    static double signedArea(List<double[]> ring) {
        double a = 0;
        for (int i = 0; i < ring.size() - 1; i++) {
            a += ring.get(i)[0] * ring.get(i + 1)[1] - ring.get(i + 1)[0] * ring.get(i)[1];
        }
        return a / 2;
    }

    private static double[] box(List<List<double[]>> parts) {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        parts.forEach(part -> part.forEach(p -> grow(b, p)));
        return b;
    }

    private static double[] bbox(List<ObjectNode> features) {
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (ObjectNode f : features) {
            collect(f.path("geometry").path("coordinates"), b);
        }
        return b;
    }

    private static void collect(JsonNode c, double[] b) {
        if (c.isArray() && c.size() >= 2 && c.get(0).isNumber()) {
            grow(b, new double[] {c.get(0).asDouble(), c.get(1).asDouble()});
        } else {
            c.forEach(child -> collect(child, b));
        }
    }

    private static void grow(double[] b, double[] p) {
        b[0] = Math.min(b[0], p[0]);
        b[1] = Math.min(b[1], p[1]);
        b[2] = Math.max(b[2], p[0]);
        b[3] = Math.max(b[3], p[1]);
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }
}
