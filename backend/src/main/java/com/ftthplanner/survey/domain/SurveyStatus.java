package com.ftthplanner.survey.domain;

/** Workflow states (ck_surveys_status, V5). See SurveyWorkflow for the allowed transitions. */
public enum SurveyStatus {
    ASSIGNED,
    IN_PROGRESS,
    SUBMITTED,
    APPROVED,
    REJECTED
}
