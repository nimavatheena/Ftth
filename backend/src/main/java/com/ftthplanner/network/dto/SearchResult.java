package com.ftthplanner.network.dto;

import java.util.UUID;

/**
 * A feature-search hit.
 *
 * @param center a point on the feature (lon, lat) to pan to
 * @param bbox   [minLon, minLat, maxLon, maxLat] to zoom to
 */
public record SearchResult(String layer, UUID id, String type, String name, String code, double[] center,
        double[] bbox) {}
