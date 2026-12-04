package com.ftthplanner.project;

import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface ProjectRepository extends JpaRepository<Project, UUID>, JpaSpecificationExecutor<Project> {

    @EntityGraph(attributePaths = "owner")
    Optional<Project> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Owner is fetched in the same query to avoid N+1 when mapping a page. */
    @Override
    @EntityGraph(attributePaths = "owner")
    Page<Project> findAll(Specification<Project> spec, Pageable pageable);

    /** Filters for the project list; null/blank arguments are ignored. */
    final class Specs {

        private Specs() {}

        static Specification<Project> inOrganization(UUID orgId) {
            return (root, q, cb) -> cb.equal(root.get("organizationId"), orgId);
        }

        static Specification<Project> matches(String text) {
            if (text == null || text.isBlank()) {
                return null;
            }
            String like = "%" + text.trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
            return (root, q, cb) -> cb.or(
                    cb.like(cb.lower(root.<String>get("name")), like, '\\'),
                    cb.like(cb.lower(cb.coalesce(root.<String>get("code"), "")), like, '\\'),
                    cb.like(cb.lower(cb.coalesce(root.<String>get("areaName"), "")), like, '\\'));
        }

        static Specification<Project> hasStatus(ProjectStatus status) {
            return status == null ? null : (root, q, cb) -> cb.equal(root.get("status"), status);
        }
    }
}
