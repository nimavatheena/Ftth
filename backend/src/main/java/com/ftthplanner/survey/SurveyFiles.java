package com.ftthplanner.survey;

import com.ftthplanner.common.tx.AfterCommit;
import com.ftthplanner.survey.storage.PhotoStorage;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Photo file layout ({@code surveys/<surveyId>/<pointId>/<photoId>.<ext>}) and clean-up.
 * Files are removed only after the database delete commits, so a rollback never loses photos.
 */
@Component
public class SurveyFiles {

    private final PhotoStorage storage;
    private final JdbcTemplate jdbc;

    public SurveyFiles(PhotoStorage storage, JdbcTemplate jdbc) {
        this.storage = storage;
        this.jdbc = jdbc;
    }

    static String surveyPrefix(UUID surveyId) {
        return "surveys/" + surveyId;
    }

    static String pointPrefix(UUID surveyId, UUID pointId) {
        return surveyPrefix(surveyId) + "/" + pointId;
    }

    static String photoKey(UUID surveyId, UUID pointId, UUID photoId, String extension) {
        return pointPrefix(surveyId, pointId) + "/" + photoId + "." + extension;
    }

    public void deleteSurveyAfterCommit(UUID surveyId) {
        AfterCommit.run("delete photos of survey " + surveyId, () -> storage.deleteAll(surveyPrefix(surveyId)));
    }

    public void deletePointAfterCommit(UUID surveyId, UUID pointId) {
        AfterCommit.run("delete photos of point " + pointId, () -> storage.deleteAll(pointPrefix(surveyId, pointId)));
    }

    public void deleteFileAfterCommit(String key) {
        AfterCommit.run("delete photo " + key, () -> storage.delete(key));
    }

    /** Call before deleting a project (its surveys cascade away in the database). */
    public void deleteProjectAfterCommit(UUID projectId) {
        List<UUID> ids = jdbc.queryForList("SELECT id FROM surveys WHERE project_id = ?", UUID.class, projectId);
        ids.forEach(this::deleteSurveyAfterCommit);
    }
}
