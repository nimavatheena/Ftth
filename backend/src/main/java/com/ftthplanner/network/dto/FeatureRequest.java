package com.ftthplanner.network.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotNull;

/**
 * A GeoJSON Feature as sent by the map: {@code {"type":"Feature","geometry":{...},"properties":{...}}}.
 * On update, {@code properties.version} must carry the version that was loaded (optimistic locking).
 */
public record FeatureRequest(@NotNull JsonNode geometry, @NotNull JsonNode properties) {}
