package com.ftthplanner.network.dto;

import com.ftthplanner.network.domain.DuctType;
import com.ftthplanner.network.domain.FeatureStatus;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record DuctAttributes(
        @NotNull DuctType ductType,
        @Size(max = 50) String code,
        @Size(max = 150) String name,
        FeatureStatus status,
        @Positive Integer diameterMm,
        @PositiveOrZero Integer subDuctCount,
        @Size(max = 30) String material,
        @PositiveOrZero @Digits(integer = 3, fraction = 2) BigDecimal depthM,
        @Size(max = 4000) String notes) implements FeatureAttributes {}
