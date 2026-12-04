package com.ftthplanner.dashboard;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Everything the dashboard (or a project's overview) shows, in one response. */
public record DashboardSummary(
        Kpis kpis,
        Map<String, Long> projectsByStatus,
        /** asset_type -> count; every type present, zero-filled. */
        Map<String, Long> assetsByType,
        /** cable_type -> km (cable length + slack); every type present, zero-filled. */
        Map<String, Double> fiberKmByCableType,
        Map<String, Long> surveysByStatus,
        /** Last 12 weeks, oldest first. */
        List<SurveyWeek> surveyTimeline,
        List<RecentProject> recentProjects,
        List<Activity> recentActivity,
        List<ProjectExtent> projectExtents) {

    /**
     * @param surveyCompletionPercent approved / all surveys × 100; null when there are no surveys
     */
    public record Kpis(
            long totalProjects,
            double totalFiberKm,
            long splitters,
            long poles,
            long handholes,
            long homesPassed,
            Double surveyCompletionPercent) {}

    public record SurveyWeek(LocalDate weekStart, long created, long submitted, long approved, long rejected) {}

    public record RecentProject(UUID id, String name, String areaName, String status, Instant updatedAt) {}

    public record Activity(
            long id, String action, String entityType, UUID projectId, String summary, String userName,
            Instant createdAt) {}

    /** @param bbox [minLon, minLat, maxLon, maxLat] */
    public record ProjectExtent(UUID id, String name, String status, double[] bbox) {}
}
