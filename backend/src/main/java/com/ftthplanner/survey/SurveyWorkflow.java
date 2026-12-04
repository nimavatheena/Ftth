package com.ftthplanner.survey;

import com.ftthplanner.survey.domain.SurveyAction;
import com.ftthplanner.survey.domain.SurveyStatus;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * The survey state machine and who may drive it.
 *
 * <pre>
 *   ASSIGNED --START--> IN_PROGRESS --SUBMIT--> SUBMITTED --APPROVE--> APPROVED
 *                           ^                       |                     |
 *                           +------REOPEN---- REJECTED <--REJECT----+      |
 *                           +---------------------REOPEN (reviewer)--------+
 * </pre>
 *
 * Capturing a point in ASSIGNED or REJECTED implicitly starts / reopens the survey.
 * Reviews follow the four-eyes principle: an assignee can't approve or reject their own survey.
 */
public final class SurveyWorkflow {

    /** The caller's relationship to a survey. */
    public record Actor(boolean isAssignee, boolean isReviewer, boolean isAdmin) {}

    private static final Set<SurveyStatus> CAPTURABLE =
            EnumSet.of(SurveyStatus.ASSIGNED, SurveyStatus.IN_PROGRESS, SurveyStatus.REJECTED);

    private SurveyWorkflow() {}

    /** Target state, or empty if the action isn't possible from this state. */
    public static Optional<SurveyStatus> target(SurveyStatus from, SurveyAction action) {
        return Optional.ofNullable(switch (action) {
            case START -> from == SurveyStatus.ASSIGNED ? SurveyStatus.IN_PROGRESS : null;
            case SUBMIT -> from == SurveyStatus.IN_PROGRESS ? SurveyStatus.SUBMITTED : null;
            case APPROVE -> from == SurveyStatus.SUBMITTED ? SurveyStatus.APPROVED : null;
            case REJECT -> from == SurveyStatus.SUBMITTED ? SurveyStatus.REJECTED : null;
            case REOPEN -> from == SurveyStatus.REJECTED || from == SurveyStatus.APPROVED
                    ? SurveyStatus.IN_PROGRESS : null;
        });
    }

    /** Whether this actor may perform the action from this state (ignores other preconditions). */
    public static boolean mayPerform(SurveyStatus from, SurveyAction action, Actor actor) {
        if (target(from, action).isEmpty()) {
            return false;
        }
        boolean fieldWorker = actor.isAssignee() || actor.isAdmin();
        boolean independentReviewer = actor.isReviewer() && !actor.isAssignee();
        return switch (action) {
            case START, SUBMIT -> fieldWorker;
            case APPROVE, REJECT -> independentReviewer;
            case REOPEN -> from == SurveyStatus.APPROVED ? actor.isReviewer() : fieldWorker || actor.isReviewer();
        };
    }

    /** Points may be captured, edited or deleted only while the survey is open for field work. */
    public static boolean isCapturable(SurveyStatus status) {
        return CAPTURABLE.contains(status);
    }
}
