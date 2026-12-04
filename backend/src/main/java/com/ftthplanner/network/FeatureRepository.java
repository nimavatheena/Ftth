package com.ftthplanner.network;

import com.ftthplanner.network.domain.NetworkFeature;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.NoRepositoryBean;

/** Common reads for the four feature tables. Each sub-interface supplies the table-specific SQL. */
@NoRepositoryBean
public interface FeatureRepository<E extends NetworkFeature> extends JpaRepository<E, UUID> {

    Optional<E> findByIdAndProjectId(UUID id, UUID projectId);

    /** Features whose bounding box overlaps the envelope ({@code &&} uses the GiST index). */
    List<E> findInBbox(UUID projectId, double minX, double minY, double maxX, double maxY, int limit);

    List<E> findAllInProject(UUID projectId, int limit);
}
