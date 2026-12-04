package com.ftthplanner.network;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.network.dto.SearchResult;
import com.ftthplanner.project.ProjectRepository;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finds features of a project by name or code across all layers (map search box). */
@Service
public class FeatureSearchService {

    private static final int LIMIT = 20;

    private static final String SQL = """
            SELECT layer, id, type, name, code,
                   ST_X(c) AS lon, ST_Y(c) AS lat,
                   ST_XMin(b) AS minx, ST_YMin(b) AS miny, ST_XMax(b) AS maxx, ST_YMax(b) AS maxy
            FROM (
                SELECT 'assets' AS layer, id, asset_type AS type, name, code,
                       ST_PointOnSurface(geom) AS c, Box2D(geom) AS b
                FROM network_assets WHERE project_id = ? AND (name ILIKE ? OR code ILIKE ?)
                UNION ALL
                SELECT 'cables', id, cable_type, name, code, ST_LineInterpolatePoint(geom, 0.5), Box2D(geom)
                FROM cables WHERE project_id = ? AND (name ILIKE ? OR code ILIKE ?)
                UNION ALL
                SELECT 'ducts', id, duct_type, name, code, ST_LineInterpolatePoint(geom, 0.5), Box2D(geom)
                FROM ducts WHERE project_id = ? AND (name ILIKE ? OR code ILIKE ?)
                UNION ALL
                SELECT 'zones', id, zone_type, name, code, ST_PointOnSurface(geom), Box2D(geom)
                FROM zones WHERE project_id = ? AND (name ILIKE ? OR code ILIKE ?)
            ) hits
            ORDER BY (lower(coalesce(name, code)) = lower(?)) DESC, coalesce(name, code)
            LIMIT %d
            """.formatted(LIMIT);

    private final JdbcTemplate jdbc;
    private final ProjectRepository projects;

    public FeatureSearchService(JdbcTemplate jdbc, ProjectRepository projects) {
        this.jdbc = jdbc;
        this.projects = projects;
    }

    @Transactional(readOnly = true)
    public List<SearchResult> search(AuthUser user, UUID projectId, String query) {
        if (!projects.existsByIdAndOrganizationId(projectId, user.organizationId())) {
            throw new NotFoundException("Project", projectId);
        }
        String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            return List.of();
        }
        // Wildcards typed by the user are matched literally (backslash is PostgreSQL's default LIKE escape).
        String like = "%" + q.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
                + "%";
        Object[] args = {
            projectId, like, like, projectId, like, like, projectId, like, like, projectId, like, like, q
        };
        return jdbc.query(SQL, (rs, i) -> new SearchResult(
                rs.getString("layer"),
                rs.getObject("id", UUID.class),
                rs.getString("type"),
                rs.getString("name"),
                rs.getString("code"),
                new double[] {rs.getDouble("lon"), rs.getDouble("lat")},
                new double[] {rs.getDouble("minx"), rs.getDouble("miny"), rs.getDouble("maxx"), rs.getDouble("maxy")}),
                args);
    }
}
