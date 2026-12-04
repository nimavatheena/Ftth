package com.ftthplanner.project.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.project.ProjectStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * @param canEdit   whether the caller may edit this project (drives the UI; the API enforces it too)
 * @param canDelete whether the caller may delete it
 */
public record ProjectResponse(
        UUID id,
        String code,
        String name,
        String areaName,
        String description,
        ProjectStatus status,
        UserRef owner,
        JsonNode boundary,
        long version,
        Instant createdAt,
        Instant updatedAt,
        boolean canEdit,
        boolean canDelete) {}
