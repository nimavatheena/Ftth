package com.ftthplanner.survey;

import com.ftthplanner.survey.domain.SurveyPoint;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SurveyPointRepository extends JpaRepository<SurveyPoint, UUID> {

    List<SurveyPoint> findBySurveyIdOrderByCapturedAtAsc(UUID surveyId);

    long countBySurveyId(UUID surveyId);
}
