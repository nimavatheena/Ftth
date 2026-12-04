package com.ftthplanner.survey.dto;

import com.fasterxml.jackson.databind.JsonNode;
import com.ftthplanner.project.dto.UserRef;
import com.ftthplanner.survey.domain.SurveyAction;
import com.ftthplanner.survey.domain.SurveyStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record SurveyResponse(
        UUID id,
        UUID projectId,
        String projectName,
        String title,
        String description,
        UserRef assignee,
        SurveyStatus status,
        LocalDate dueDate,
        boolean overdue,
        JsonNode area,
        Instant submittedAt,
        UserRef reviewer,
        Instant reviewedAt,
        String reviewComment,
        long pointCount,
        long photoCount,
        long version,
        Instant createdAt,
        Instant updatedAt,
        Permissions permissions) {

    /**
     * What the caller may do right now (drives the UI; the API enforces the same rules).
     *
     * @param actions workflow transitions currently available to the caller
     */
    public record Permissions(boolean canEdit, boolean canDelete, boolean canCapture, List<SurveyAction> actions) {}
}
