package com.ftthplanner.network.analysis;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.BadRequestException;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.network.analysis.NetworkModel.AssetNode;
import com.ftthplanner.network.analysis.NetworkModel.CableEdge;
import com.ftthplanner.network.domain.AssetType;
import com.ftthplanner.project.ProjectRepository;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Loads a project's network for analysis, and answers nearest-asset queries. */
@Service
public class NetworkAnalysisService {

    /** One nearby asset. */
    public record Nearby(UUID id, String assetType, String name, String code, double lon, double lat,
            double distanceM) {}

    private final JdbcTemplate jdbc;
    private final ProjectRepository projects;

    public NetworkAnalysisService(JdbcTemplate jdbc, ProjectRepository projects) {
        this.jdbc = jdbc;
        this.projects = projects;
    }

    @Transactional(readOnly = true)
    public AnalysisResult analyze(AuthUser user, UUID projectId, LossBudget.Settings settings) {
        requireProject(user, projectId);
        validate(settings);
        return NetworkAnalyzer.analyze(load(projectId), settings);
    }

    NetworkModel load(UUID projectId) {
        List<AssetNode> assets = jdbc.query("""
                SELECT id, asset_type, coalesce(name, code) AS label, splitter_ratio, parent_asset_id, homes_count,
                       ST_X(geom) AS lon, ST_Y(geom) AS lat
                FROM network_assets WHERE project_id = ?
                """, (rs, i) -> new AssetNode(
                rs.getObject("id", UUID.class),
                rs.getString("asset_type"),
                label(rs.getString("label"), rs.getString("asset_type")),
                rs.getString("splitter_ratio"),
                rs.getObject("parent_asset_id", UUID.class),
                (Integer) rs.getObject("homes_count"),
                rs.getDouble("lon"), rs.getDouble("lat")), projectId);
        List<CableEdge> cables = jdbc.query("""
                SELECT id, cable_type, coalesce(name, code) AS label, from_asset_id, to_asset_id,
                       coalesce(length_m, 0) AS length_m, slack_m,
                       ST_X(ST_StartPoint(geom)) AS x1, ST_Y(ST_StartPoint(geom)) AS y1,
                       ST_X(ST_EndPoint(geom)) AS x2, ST_Y(ST_EndPoint(geom)) AS y2
                FROM cables WHERE project_id = ?
                """, (rs, i) -> new CableEdge(
                rs.getObject("id", UUID.class),
                rs.getString("cable_type"),
                rs.getString("label") != null ? rs.getString("label") : "a " + rs.getString("cable_type").toLowerCase(Locale.ROOT) + " cable",
                rs.getObject("from_asset_id", UUID.class),
                rs.getObject("to_asset_id", UUID.class),
                rs.getDouble("length_m"), rs.getDouble("slack_m"),
                new double[] {rs.getDouble("x1"), rs.getDouble("y1")},
                new double[] {rs.getDouble("x2"), rs.getDouble("y2")}), projectId);
        return new NetworkModel(assets, cables);
    }

    /**
     * Nearest assets of the given types to a point — PostGIS KNN ({@code <->}) on the GiST index,
     * with the true geodesic distance reported.
     */
    @Transactional(readOnly = true)
    public List<Nearby> nearest(AuthUser user, UUID projectId, double lon, double lat, Set<AssetType> types,
            UUID excludeId, int limit) {
        requireProject(user, projectId);
        if (!Double.isFinite(lon) || !Double.isFinite(lat) || lon < -180 || lon > 180 || lat < -90 || lat > 90) {
            throw new BadRequestException("lon/lat out of range");
        }
        // Enum names only — safe to inline.
        String typeFilter = types.isEmpty() ? "" : " AND asset_type IN (" + types.stream()
                .map(t -> "'" + t.name() + "'").collect(Collectors.joining(",")) + ")";
        return jdbc.query("""
                WITH pt AS (SELECT ST_SetSRID(ST_MakePoint(?, ?), 4326) AS g)
                SELECT a.id, a.asset_type, a.name, a.code, ST_X(a.geom) AS lon, ST_Y(a.geom) AS lat,
                       ST_Distance(a.geom::geography, pt.g::geography) AS d
                FROM network_assets a, pt
                WHERE a.project_id = ? AND a.id IS DISTINCT FROM ?""" + typeFilter + """

                ORDER BY a.geom <-> pt.g
                LIMIT ?
                """, (rs, i) -> new Nearby(rs.getObject("id", UUID.class), rs.getString("asset_type"),
                rs.getString("name"), rs.getString("code"), rs.getDouble("lon"), rs.getDouble("lat"),
                Math.round(rs.getDouble("d") * 10) / 10.0),
                lon, lat, projectId, excludeId, Math.max(1, Math.min(limit, 20)));
    }

    private void requireProject(AuthUser user, UUID projectId) {
        if (!projects.existsByIdAndOrganizationId(projectId, user.organizationId())) {
            throw new NotFoundException("Project", projectId);
        }
    }

    private static void validate(LossBudget.Settings s) {
        if (s.budgetDb() <= 0 || s.budgetDb() > 60 || s.marginDb() < 0 || s.marginDb() > 20
                || s.attenuationDbPerKm() <= 0 || s.attenuationDbPerKm() > 2 || s.connectorLossDb() < 0
                || s.connectorLossDb() > 2 || s.spliceLossDb() < 0 || s.spliceLossDb() > 1
                || s.maxSplit() < 2 || s.maxSplit() > 1024 || s.maxCascadeLevels() < 1 || s.maxCascadeLevels() > 5) {
            throw new BadRequestException("Loss budget settings are out of range.");
        }
    }

    private static String label(String label, String type) {
        if (label != null) {
            return label;
        }
        String t = type.replace('_', ' ').toLowerCase(Locale.ROOT);
        return "an unnamed " + t;
    }
}
