package com.ftthplanner.network.analysis;

import java.util.List;
import java.util.UUID;

/** Outcome of a network check: per-customer paths with loss budgets, and a list of issues. */
public record AnalysisResult(
        LossBudget.Settings settings,
        Summary summary,
        List<CustomerPath> customers,
        List<Issue> issues) {

    public record Summary(
            int customers,
            int connected,
            int pass,
            int marginal,
            int fail,
            Double worstLossDb,
            int errors,
            int warnings) {}

    public record SplitterRef(UUID id, String label, String ratio) {}

    public record CustomerPath(
            UUID assetId,
            String label,
            int homes,
            UUID oltId,
            double pathLengthM,
            int cableCount,
            List<SplitterRef> splitters,
            /** product of the cascade, e.g. "1:32" */
            String totalSplit,
            LossBudget.Result loss,
            double lon,
            double lat) {}

    public enum Severity {
        ERROR,
        WARNING
    }

    /**
     * @param code   stable machine-readable kind, e.g. CUSTOMER_UNREACHABLE
     * @param layer  "assets" or "cables", to select the feature on the map
     */
    public record Issue(Severity severity, String code, String message, String layer, UUID featureId,
            double lon, double lat) {}
}
