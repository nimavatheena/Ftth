package com.ftthplanner.project.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.project.ProjectStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Create / full update of a project.
 *
 * @param ownerId  defaults to the caller on create; must be an enabled ADMIN or PLANNER of the organization
 * @param boundary optional GeoJSON Polygon (EPSG:4326)
 * @param version  required on update (optimistic locking); ignored on create
 */
public record ProjectRequest(
        @Size(max = 30) String code,
        @NotBlank @Size(max = 150) String name,
        @Size(max = 150) String areaName,
        @Size(max = 4000) String description,
        ProjectStatus status,
        UUID ownerId,
        JsonNode boundary,
        Long version) {}
