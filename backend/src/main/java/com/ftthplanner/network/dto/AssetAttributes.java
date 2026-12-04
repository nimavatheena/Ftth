package com.ftthplanner.network.dto;

import com.ftthplanner.network.domain.AssetType;
import com.ftthplanner.network.domain.FeatureStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * @param capacity      ports / fibres / slots
 * @param splitterRatio SPLITTER only, e.g. "1:8"
 * @param homesCount    CUSTOMER only: households at this address
 */
public record AssetAttributes(
        @NotNull AssetType assetType,
        @Size(max = 50) String code,
        @Size(max = 150) String name,
        FeatureStatus status,
        @Positive Integer capacity,
        @Pattern(regexp = "^1:(2|4|8|16|32|64|128)$", message = "must be 1:2, 1:4 … 1:128") String splitterRatio,
        @PositiveOrZero Integer homesCount,
        @Size(max = 255) String address,
        @Size(max = 4000) String notes) implements FeatureAttributes {}
