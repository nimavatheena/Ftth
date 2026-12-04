package com.ftthplanner.dashboard;

import com.ftthplanner.auth.AuthUser;
import com.ftthplanner.common.error.NotFoundException;
import com.ftthplanner.dashboard.DashboardSummary.Activity;
import com.ftthplanner.dashboard.DashboardSummary.Kpis;
import com.ftthplanner.dashboard.DashboardSummary.ProjectExtent;
import com.ftthplanner.dashboard.DashboardSummary.RecentProject;
import com.ftthplanner.dashboard.DashboardSummary.SurveyWeek;
import com.ftthplanner.project.ProjectRepository;
import java.sql.Timestamp;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aggregates for the dashboard. Plain SQL: these are reporting queries over several tables,
 * and the database does the summing. Every query is scoped to the caller's organization and,
 * optionally, a single project ({@code CAST(:pid AS uuid) IS NULL OR p.id = :pid}).
 */
@Service
public class DashboardService {

    private static final List<String> PROJECT_STATUSES =
            List.of("PLANNING", "DESIGN", "IN_PROGRESS", "ON_HOLD", "COMPLETED", "ARCHIVED");
    private static final List<String> ASSET_TYPES =
            List.of("OLT", "FDT", "FAT", "SPLITTER", "SPLICE_CLOSURE", "HANDHOLE", "POLE", "CUSTOMER");
    private static final List<String> CABLE_TYPES = List.of("FEEDER", "DISTRIBUTION", "DROP");
    private static final List<String> SURVEY_STATUSES =
            List.of("ASSIGNED", "IN_PROGRESS", "SUBMITTED", "APPROVED", "REJECTED");

    private static final String SCOPE = " p.organization_id = :org AND (CAST(:pid AS uuid) IS NULL OR p.id = :pid) ";

    private final NamedParameterJdbcTemplate jdbc;
    private final ProjectRepository projects;

    public DashboardService(NamedParameterJdbcTemplate jdbc, ProjectRepository projects) {
        this.jdbc = jdbc;
        this.projects = projects;
    }

    @Transactional(readOnly = true)
    public DashboardSummary summary(AuthUser user, UUID projectId) {
        if (projectId != null && !projects.existsByIdAndOrganizationId(projectId, user.organizationId())) {
            throw new NotFoundException("Project", projectId);
        }
        var params = new MapSqlParameterSource()
                .addValue("org", user.organizationId())
                .addValue("pid", projectId, java.sql.Types.OTHER);

        Map<String, Long> projectsByStatus = counts(params, PROJECT_STATUSES,
                "SELECT p.status AS k, count(*) AS v FROM projects p WHERE" + SCOPE + "GROUP BY p.status");
        Map<String, Long> assets = counts(params, ASSET_TYPES, """
                SELECT a.asset_type AS k, count(*) AS v
                FROM network_assets a JOIN projects p ON p.id = a.project_id
                WHERE""" + SCOPE + "GROUP BY a.asset_type");
        Map<String, Double> fiber = fiberKm(params);
        Map<String, Long> surveys = counts(params, SURVEY_STATUSES, """
                SELECT s.status AS k, count(*) AS v
                FROM surveys s JOIN projects p ON p.id = s.project_id
                WHERE""" + SCOPE + "GROUP BY s.status");

        // Homes passed = homes of customer premises inside the project's service area(s), each counted
        // once even where areas overlap. Projects without a service area yet count all their customers.
        long homesPassed = jdbc.queryForObject("""
                SELECT coalesce(sum(coalesce(a.homes_count, 1)), 0)
                FROM network_assets a JOIN projects p ON p.id = a.project_id
                WHERE a.asset_type = 'CUSTOMER'
                  AND (NOT EXISTS (SELECT 1 FROM zones z WHERE z.project_id = a.project_id AND z.zone_type = 'SERVICE_AREA')
                       OR EXISTS (SELECT 1 FROM zones z WHERE z.project_id = a.project_id AND z.zone_type = 'SERVICE_AREA'
                                  AND ST_Intersects(a.geom, z.geom)))
                  AND""" + SCOPE, params, Long.class);

        long totalSurveys = surveys.values().stream().mapToLong(Long::longValue).sum();
        Double completion = totalSurveys == 0 ? null
                : Math.round(surveys.get("APPROVED") * 1000.0 / totalSurveys) / 10.0;

        var kpis = new Kpis(
                projectsByStatus.values().stream().mapToLong(Long::longValue).sum(),
                Math.round(fiber.values().stream().mapToDouble(Double::doubleValue).sum() * 100) / 100.0,
                assets.get("SPLITTER"),
                assets.get("POLE"),
                assets.get("HANDHOLE"),
                homesPassed,
                completion);

        return new DashboardSummary(kpis, projectsByStatus, assets, fiber, surveys,
                surveyTimeline(params), recentProjects(params), recentActivity(params), extents(params));
    }

    // ------------------------------------------------------------------ queries

    private Map<String, Long> counts(MapSqlParameterSource params, List<String> keys, String sql) {
        Map<String, Long> out = new LinkedHashMap<>();
        keys.forEach(k -> out.put(k, 0L));
        jdbc.query(sql, params, rs -> {
            out.put(rs.getString("k"), rs.getLong("v"));
        });
        return out;
    }

    private Map<String, Double> fiberKm(MapSqlParameterSource params) {
        Map<String, Double> out = new LinkedHashMap<>();
        CABLE_TYPES.forEach(k -> out.put(k, 0.0));
        jdbc.query("""
                SELECT c.cable_type AS k, coalesce(sum(coalesce(c.length_m, 0) + c.slack_m), 0) / 1000.0 AS km
                FROM cables c JOIN projects p ON p.id = c.project_id
                WHERE""" + SCOPE + "GROUP BY c.cable_type", params, rs -> {
            out.put(rs.getString("k"), Math.round(rs.getDouble("km") * 100) / 100.0);
        });
        return out;
    }

    /** Weekly counts of survey events over the last 12 weeks (Monday-based, DB time zone). */
    private List<SurveyWeek> surveyTimeline(MapSqlParameterSource params) {
        return jdbc.query("""
                WITH weeks AS (
                    SELECT generate_series(date_trunc('week', now()) - interval '11 weeks',
                                           date_trunc('week', now()), interval '1 week') AS wk
                ), s AS (
                    SELECT s.* FROM surveys s JOIN projects p ON p.id = s.project_id WHERE""" + SCOPE + """
                )
                SELECT w.wk::date AS week_start,
                       (SELECT count(*) FROM s WHERE date_trunc('week', s.created_at) = w.wk)   AS created,
                       (SELECT count(*) FROM s WHERE date_trunc('week', s.submitted_at) = w.wk) AS submitted,
                       (SELECT count(*) FROM s WHERE s.status = 'APPROVED'
                                                AND date_trunc('week', s.reviewed_at) = w.wk)  AS approved,
                       (SELECT count(*) FROM s WHERE s.status = 'REJECTED'
                                                AND date_trunc('week', s.reviewed_at) = w.wk)  AS rejected
                FROM weeks w
                ORDER BY w.wk
                """, params, (rs, i) -> new SurveyWeek(
                rs.getDate("week_start").toLocalDate(),
                rs.getLong("created"), rs.getLong("submitted"), rs.getLong("approved"), rs.getLong("rejected")));
    }

    private List<RecentProject> recentProjects(MapSqlParameterSource params) {
        return jdbc.query("""
                SELECT p.id, p.name, p.area_name, p.status, p.updated_at
                FROM projects p WHERE""" + SCOPE + """
                ORDER BY p.updated_at DESC LIMIT 5
                """, params, (rs, i) -> new RecentProject(
                rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("area_name"),
                rs.getString("status"), rs.getTimestamp("updated_at").toInstant()));
    }

    private List<Activity> recentActivity(MapSqlParameterSource params) {
        return jdbc.query("""
                SELECT l.id, l.action, l.entity_type, l.project_id, l.summary, l.created_at,
                       coalesce(u.full_name, l.user_email) AS user_name
                FROM audit_log l
                LEFT JOIN users u ON u.id = l.user_id
                WHERE l.organization_id = :org
                  AND (CAST(:pid AS uuid) IS NULL OR l.project_id = :pid)
                  AND l.action NOT IN ('LOGIN', 'LOGIN_FAILED', 'LOGOUT')
                ORDER BY l.created_at DESC, l.id DESC
                LIMIT 10
                """, params, (rs, i) -> {
            Timestamp ts = rs.getTimestamp("created_at");
            return new Activity(rs.getLong("id"), rs.getString("action"), rs.getString("entity_type"),
                    rs.getObject("project_id", UUID.class), rs.getString("summary"), rs.getString("user_name"),
                    ts.toInstant());
        });
    }

    /** Project boundary extent, or else the extent of all its features. Projects with neither are omitted. */
    private List<ProjectExtent> extents(MapSqlParameterSource params) {
        return jdbc.query("""
                SELECT p.id, p.name, p.status,
                       ST_XMin(e.box) AS minx, ST_YMin(e.box) AS miny, ST_XMax(e.box) AS maxx, ST_YMax(e.box) AS maxy
                FROM projects p
                CROSS JOIN LATERAL (
                    SELECT coalesce(Box2D(p.boundary), (
                        SELECT ST_Extent(f.geom) FROM (
                            SELECT geom FROM network_assets WHERE project_id = p.id
                            UNION ALL SELECT geom FROM cables WHERE project_id = p.id
                            UNION ALL SELECT geom FROM ducts  WHERE project_id = p.id
                            UNION ALL SELECT geom FROM zones  WHERE project_id = p.id
                        ) f)) AS box
                ) e
                WHERE""" + SCOPE + """
                  AND e.box IS NOT NULL
                ORDER BY p.updated_at DESC
                LIMIT 200
                """, params, (rs, i) -> new ProjectExtent(
                rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("status"),
                new double[] {rs.getDouble("minx"), rs.getDouble("miny"), rs.getDouble("maxx"), rs.getDouble("maxy")}));
    }
}
