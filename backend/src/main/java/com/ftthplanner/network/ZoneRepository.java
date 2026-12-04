package com.ftthplanner.network;

import com.ftthplanner.network.domain.Zone;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ZoneRepository extends FeatureRepository<Zone> {

    @Override
    @Query(value = """
            SELECT * FROM zones
            WHERE project_id = :projectId
              AND geom && ST_MakeEnvelope(:minX, :minY, :maxX, :maxY, 4326)
            LIMIT :limit
            """, nativeQuery = true)
    List<Zone> findInBbox(@Param("projectId") UUID projectId, @Param("minX") double minX, @Param("minY") double minY,
            @Param("maxX") double maxX, @Param("maxY") double maxY, @Param("limit") int limit);

    @Override
    @Query(value = "SELECT * FROM zones WHERE project_id = :projectId LIMIT :limit", nativeQuery = true)
    List<Zone> findAllInProject(@Param("projectId") UUID projectId, @Param("limit") int limit);
}
