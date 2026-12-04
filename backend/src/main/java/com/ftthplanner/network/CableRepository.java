package com.ftthplanner.network;

import com.ftthplanner.network.domain.Cable;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CableRepository extends FeatureRepository<Cable> {

    @Override
    @Query(value = """
            SELECT * FROM cables
            WHERE project_id = :projectId
              AND geom && ST_MakeEnvelope(:minX, :minY, :maxX, :maxY, 4326)
            LIMIT :limit
            """, nativeQuery = true)
    List<Cable> findInBbox(@Param("projectId") UUID projectId, @Param("minX") double minX, @Param("minY") double minY,
            @Param("maxX") double maxX, @Param("maxY") double maxY, @Param("limit") int limit);

    @Override
    @Query(value = "SELECT * FROM cables WHERE project_id = :projectId LIMIT :limit", nativeQuery = true)
    List<Cable> findAllInProject(@Param("projectId") UUID projectId, @Param("limit") int limit);
}
