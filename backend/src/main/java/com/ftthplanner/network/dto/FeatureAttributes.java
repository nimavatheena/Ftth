package com.ftthplanner.network.dto;

import com.ftthplanner.network.domain.FeatureStatus;

/** Attributes every network feature has. Layer-specific records add their own. */
public interface FeatureAttributes {

    String code();

    String name();

    /** null = keep current (update) or PLANNED (create). */
    FeatureStatus status();

    String notes();
}
