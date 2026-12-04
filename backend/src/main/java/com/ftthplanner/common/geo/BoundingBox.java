package com.ftthplanner.common.geo;

import com.ftthplanner.common.error.BadRequestException;

/**
 * A WGS84 (EPSG:4326) bounding box from a {@code ?bbox=minx,miny,maxx,maxy}
 * query parameter, i.e. {@code minLon,minLat,maxLon,maxLat}.
 *
 * <p>Used in repository queries as
 * {@code geom && ST_MakeEnvelope(:minX, :minY, :maxX, :maxY, 4326)}, which hits the GiST index.
 */
public record BoundingBox(double minX, double minY, double maxX, double maxY) {

    public BoundingBox {
        if (!Double.isFinite(minX) || !Double.isFinite(minY) || !Double.isFinite(maxX) || !Double.isFinite(maxY)) {
            throw new BadRequestException("bbox values must be finite numbers");
        }
        if (minX < -180 || maxX > 180 || minY < -90 || maxY > 90) {
            throw new BadRequestException("bbox must be within lon [-180,180] and lat [-90,90]");
        }
        if (minX >= maxX || minY >= maxY) {
            throw new BadRequestException("bbox must satisfy minx < maxx and miny < maxy");
        }
    }

    /** Parses {@code "minx,miny,maxx,maxy"}. */
    public static BoundingBox parse(String value) {
        if (value == null || value.isBlank()) {
            throw new BadRequestException("bbox is empty");
        }
        String[] parts = value.split(",");
        if (parts.length != 4) {
            throw new BadRequestException("bbox must have 4 comma-separated numbers: minx,miny,maxx,maxy");
        }
        double[] v = new double[4];
        for (int i = 0; i < 4; i++) {
            try {
                v[i] = Double.parseDouble(parts[i].trim());
            } catch (NumberFormatException e) {
                throw new BadRequestException("bbox value '" + parts[i].trim() + "' is not a number");
            }
        }
        return new BoundingBox(v[0], v[1], v[2], v[3]);
    }
}
