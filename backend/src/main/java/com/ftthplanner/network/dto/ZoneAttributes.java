package com.ftthplanner.network.dto;

import com.ftthplanner.network.domain.FeatureStatus;
import com.ftthplanner.network.domain.ZoneType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ZoneAttributes(
        @NotNull ZoneType zoneType,
        @Size(max = 50) String code,
        @Size(max = 150) String name,
        FeatureStatus status,
        @Size(max = 4000) String notes) implements FeatureAttributes {}
