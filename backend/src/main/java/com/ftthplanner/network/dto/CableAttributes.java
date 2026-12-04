package com.ftthplanner.network.dto;

import com.ftthplanner.network.domain.CableInstallation;
import com.ftthplanner.network.domain.CableType;
import com.ftthplanner.network.domain.FeatureStatus;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** @param slackM extra length for service loops / storage coils, added to the drawn length in totals */
public record CableAttributes(
        @NotNull CableType cableType,
        @Size(max = 50) String code,
        @Size(max = 150) String name,
        FeatureStatus status,
        @Positive @Max(3456) Integer coreCount,
        @Size(max = 20) String fiberType,
        CableInstallation installation,
        @PositiveOrZero @Digits(integer = 8, fraction = 2) BigDecimal slackM,
        @Size(max = 4000) String notes) implements FeatureAttributes {}
