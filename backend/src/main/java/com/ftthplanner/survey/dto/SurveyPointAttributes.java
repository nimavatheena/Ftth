package com.ftthplanner.survey.dto;

import com.ftthplanner.survey.domain.BuildingType;
import com.ftthplanner.survey.domain.DuctAvailability;
import com.ftthplanner.survey.domain.Obstruction;
import com.ftthplanner.survey.domain.PoleCondition;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Observations at a survey point (GeoJSON properties).
 *
 * @param gpsAccuracyM accuracy radius reported by the device's Geolocation API
 * @param capturedAt   when it was captured on the device (may be earlier than upload when offline)
 */
public record SurveyPointAttributes(
        @PositiveOrZero @Digits(integer = 6, fraction = 2) BigDecimal gpsAccuracyM,
        Instant capturedAt,
        PoleCondition poleCondition,
        DuctAvailability ductAvailability,
        Obstruction obstruction,
        BuildingType buildingType,
        @PositiveOrZero @Max(100000) Integer homesCount,
        @Size(max = 4000) String remarks) {}
