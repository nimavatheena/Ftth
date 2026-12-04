package com.ftthplanner.survey.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Create or update a survey task.
 *
 * @param area    optional GeoJSON Polygon the surveyor should cover
 * @param version required on update (optimistic locking)
 */
public record SurveyRequest(
        @NotBlank @Size(max = 150) String title,
        @Size(max = 4000) String description,
        UUID assigneeId,
        LocalDate dueDate,
        JsonNode area,
        Long version) {}
