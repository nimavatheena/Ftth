package com.ftthplanner.survey;

import static com.ftthplanner.survey.domain.SurveyAction.APPROVE;
import static com.ftthplanner.survey.domain.SurveyAction.REJECT;
import static com.ftthplanner.survey.domain.SurveyAction.REOPEN;
import static com.ftthplanner.survey.domain.SurveyAction.START;
import static com.ftthplanner.survey.domain.SurveyAction.SUBMIT;
import static com.ftthplanner.survey.domain.SurveyStatus.APPROVED;
import static com.ftthplanner.survey.domain.SurveyStatus.ASSIGNED;
import static com.ftthplanner.survey.domain.SurveyStatus.IN_PROGRESS;
import static com.ftthplanner.survey.domain.SurveyStatus.REJECTED;
import static com.ftthplanner.survey.domain.SurveyStatus.SUBMITTED;
import static org.assertj.core.api.Assertions.assertThat;

import com.ftthplanner.survey.SurveyWorkflow.Actor;
import com.ftthplanner.survey.domain.SurveyAction;
import com.ftthplanner.survey.domain.SurveyStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class SurveyWorkflowTest {

    private static final Actor SURVEYOR = new Actor(true, false, false);
    private static final Actor PLANNER = new Actor(false, true, false);
    private static final Actor ADMIN = new Actor(false, true, true);
    private static final Actor VIEWER = new Actor(false, false, false);

    @ParameterizedTest
    @CsvSource({
        "ASSIGNED,START,IN_PROGRESS",
        "IN_PROGRESS,SUBMIT,SUBMITTED",
        "SUBMITTED,APPROVE,APPROVED",
        "SUBMITTED,REJECT,REJECTED",
        "REJECTED,REOPEN,IN_PROGRESS",
        "APPROVED,REOPEN,IN_PROGRESS",
    })
    void validTransitions(SurveyStatus from, SurveyAction action, SurveyStatus to) {
        assertThat(SurveyWorkflow.target(from, action)).contains(to);
    }

    @ParameterizedTest
    @CsvSource({
        "ASSIGNED,SUBMIT", "ASSIGNED,APPROVE", "IN_PROGRESS,APPROVE", "IN_PROGRESS,START",
        "SUBMITTED,SUBMIT", "APPROVED,REJECT", "REJECTED,APPROVE", "IN_PROGRESS,REOPEN",
    })
    void invalidTransitions(SurveyStatus from, SurveyAction action) {
        assertThat(SurveyWorkflow.target(from, action)).isEmpty();
    }

    @Test
    void fieldWorkIsForTheAssigneeOrAnAdmin() {
        assertThat(SurveyWorkflow.mayPerform(IN_PROGRESS, SUBMIT, SURVEYOR)).isTrue();
        assertThat(SurveyWorkflow.mayPerform(IN_PROGRESS, SUBMIT, ADMIN)).isTrue();
        assertThat(SurveyWorkflow.mayPerform(IN_PROGRESS, SUBMIT, PLANNER)).isFalse();
        assertThat(SurveyWorkflow.mayPerform(ASSIGNED, START, VIEWER)).isFalse();
    }

    @Test
    void reviewsNeedAnIndependentReviewer() {
        assertThat(SurveyWorkflow.mayPerform(SUBMITTED, APPROVE, PLANNER)).isTrue();
        assertThat(SurveyWorkflow.mayPerform(SUBMITTED, REJECT, ADMIN)).isTrue();
        assertThat(SurveyWorkflow.mayPerform(SUBMITTED, APPROVE, SURVEYOR)).isFalse();
        // a planner assigned to their own survey can't approve it
        assertThat(SurveyWorkflow.mayPerform(SUBMITTED, APPROVE, new Actor(true, true, false))).isFalse();
    }

    @Test
    void reopening() {
        assertThat(SurveyWorkflow.mayPerform(REJECTED, REOPEN, SURVEYOR)).isTrue();
        assertThat(SurveyWorkflow.mayPerform(APPROVED, REOPEN, SURVEYOR)).as("approved is closed for the surveyor").isFalse();
        assertThat(SurveyWorkflow.mayPerform(APPROVED, REOPEN, PLANNER)).isTrue();
    }

    @Test
    void captureOnlyWhileOpen() {
        assertThat(SurveyWorkflow.isCapturable(ASSIGNED)).isTrue();
        assertThat(SurveyWorkflow.isCapturable(REJECTED)).isTrue();
        assertThat(SurveyWorkflow.isCapturable(SUBMITTED)).isFalse();
        assertThat(SurveyWorkflow.isCapturable(APPROVED)).isFalse();
    }
}
