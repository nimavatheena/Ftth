package com.ftthplanner.survey.dto;

import com.ftthplanner.survey.domain.SurveyAction;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** @param comment required when rejecting: tells the surveyor what to fix */
public record TransitionRequest(@NotNull SurveyAction action, @Size(max = 2000) String comment) {}
