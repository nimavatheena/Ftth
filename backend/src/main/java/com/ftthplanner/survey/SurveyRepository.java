package com.ftthplanner.survey;

import com.ftthplanner.survey.domain.Survey;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SurveyRepository extends JpaRepository<Survey, UUID>, JpaSpecificationExecutor<Survey> {

    /** A survey, only if its project belongs to the organization. */
    @EntityGraph(attributePaths = {"assignee", "reviewer"})
    @Query("""
            select s from Survey s
            where s.id = :id
              and s.projectId in (select p.id from Project p where p.organizationId = :orgId)
            """)
    Optional<Survey> findInOrganization(@Param("id") UUID id, @Param("orgId") UUID organizationId);

    @Override
    @EntityGraph(attributePaths = {"assignee", "reviewer"})
    Page<Survey> findAll(Specification<Survey> spec, Pageable pageable);
}
