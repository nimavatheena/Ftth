package com.ftthplanner.survey;

import com.ftthplanner.survey.domain.SurveyPhoto;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SurveyPhotoRepository extends JpaRepository<SurveyPhoto, UUID> {

    List<SurveyPhoto> findBySurveyPointIdInOrderByCreatedAtAsc(Collection<UUID> pointIds);

    List<SurveyPhoto> findBySurveyPointId(UUID pointId);

    long countBySurveyPointId(UUID pointId);
}
