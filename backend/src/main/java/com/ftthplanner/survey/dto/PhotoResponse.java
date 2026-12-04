package com.ftthplanner.survey.dto;

import java.time.Instant;
import java.util.UUID;

public record PhotoResponse(UUID id, UUID pointId, String caption, String contentType, long sizeBytes, Instant createdAt) {}
