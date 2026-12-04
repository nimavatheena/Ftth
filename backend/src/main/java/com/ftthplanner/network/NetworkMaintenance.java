package com.ftthplanner.network;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps derived network data consistent after any change in a project:
 * <ul>
 *   <li>cable / duct ends → the asset at that vertex ({@code from_asset_id}, {@code to_asset_id})</li>
 *   <li>splitters → the cabinet, box or closure they sit in ({@code parent_asset_id})</li>
 *   <li>zones → number of homes inside ({@code homes_passed})</li>
 * </ul>
 * Each step is one set-based UPDATE using the GiST indexes (KNN {@code <->}), so recomputing the
 * whole project is cheap and always correct — no incremental bookkeeping that could drift.
 */
@Component
public class NetworkMaintenance {

    private final JdbcTemplate jdbc;
    private final double snapToleranceM;
    private final double containerToleranceM;

    public NetworkMaintenance(JdbcTemplate jdbc,
            @Value("${app.network.snap-tolerance-m:2.0}") double snapToleranceM,
            @Value("${app.network.container-tolerance-m:5.0}") double containerToleranceM) {
        this.jdbc = jdbc;
        this.snapToleranceM = snapToleranceM;
        this.containerToleranceM = containerToleranceM;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void refresh(UUID projectId) {
        linkLineEnds("cables", projectId);
        linkLineEnds("ducts", projectId);
        assignContainers(projectId);
        countHomesPassed(projectId);
    }

    /** Nearest asset within the tolerance of each end vertex (null if none). Table name is a constant. */
    private void linkLineEnds(String table, UUID projectId) {
        jdbc.update("""
                UPDATE %1$s l SET
                  from_asset_id = (
                    SELECT a.id FROM network_assets a
                    WHERE a.project_id = l.project_id
                      AND ST_DWithin(a.geom::geography, ST_StartPoint(l.geom)::geography, ?)
                    ORDER BY a.geom <-> ST_StartPoint(l.geom), (a.asset_type = 'SPLITTER') DESC
                    LIMIT 1),
                  to_asset_id = (
                    SELECT a.id FROM network_assets a
                    WHERE a.project_id = l.project_id
                      AND ST_DWithin(a.geom::geography, ST_EndPoint(l.geom)::geography, ?)
                    ORDER BY a.geom <-> ST_EndPoint(l.geom), (a.asset_type = 'SPLITTER') DESC
                    LIMIT 1)
                WHERE l.project_id = ?
                """.formatted(table), snapToleranceM, snapToleranceM, projectId);
    }

    private void assignContainers(UUID projectId) {
        jdbc.update("""
                UPDATE network_assets s SET parent_asset_id = (
                    SELECT c.id FROM network_assets c
                    WHERE c.project_id = s.project_id
                      AND c.id <> s.id
                      AND c.asset_type IN ('FDT', 'FAT', 'SPLICE_CLOSURE', 'OLT')
                      AND ST_DWithin(c.geom::geography, s.geom::geography, ?)
                    ORDER BY c.geom <-> s.geom
                    LIMIT 1)
                WHERE s.project_id = ? AND s.asset_type = 'SPLITTER'
                """, containerToleranceM, projectId);
    }

    /** Customer premises inside (or on the edge of) each zone; an empty homes_count counts as one home. */
    private void countHomesPassed(UUID projectId) {
        jdbc.update("""
                UPDATE zones z SET homes_passed = (
                    SELECT coalesce(sum(coalesce(a.homes_count, 1)), 0)
                    FROM network_assets a
                    WHERE a.project_id = z.project_id
                      AND a.asset_type = 'CUSTOMER'
                      AND ST_Intersects(a.geom, z.geom))
                WHERE z.project_id = ?
                """, projectId);
    }
}
