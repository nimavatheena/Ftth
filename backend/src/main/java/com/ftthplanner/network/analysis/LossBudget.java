package com.ftthplanner.network.analysis;

import java.util.List;
import java.util.Map;

/**
 * Optical loss budget of one ONT path: fiber attenuation + splitters + connectors + splices,
 * compared with the PON class budget minus a safety margin.
 */
public final class LossBudget {

    /**
     * Inputs. Defaults: GPON class B+ (28 dB), 3 dB margin, worst-case 1310 nm attenuation
     * of G.652/G.657 fiber, typical connector / fusion-splice losses.
     */
    public record Settings(
            double budgetDb,
            double marginDb,
            double attenuationDbPerKm,
            double connectorLossDb,
            double spliceLossDb,
            int maxSplit,
            int maxCascadeLevels) {

        public static Settings defaults() {
            return new Settings(28.0, 3.0, 0.35, 0.3, 0.1, 64, 2);
        }
    }

    public enum Status {
        /** Loss ≤ budget − margin. */
        PASS,
        /** Within budget but eating into the safety margin. */
        MARGINAL,
        FAIL
    }

    public record Result(
            double fiberLossDb,
            double splitterLossDb,
            double connectorLossDb,
            double spliceLossDb,
            double totalDb,
            /** budget − total; negative = over budget */
            double headroomDb,
            Status status) {}

    /** Insertion loss of balanced PLC splitters (max values, ITU-T G.671-class parts). */
    private static final Map<Integer, Double> SPLITTER_LOSS = Map.of(
            2, 3.7, 4, 7.3, 8, 10.5, 16, 13.7, 32, 17.1, 64, 20.5, 128, 23.8);

    private LossBudget() {}

    public static double splitterLoss(int outputs) {
        Double known = SPLITTER_LOSS.get(outputs);
        // Unknown ratio: ideal split loss plus ~1 dB excess.
        return known != null ? known : 10 * Math.log10(outputs) + 1.0;
    }

    /**
     * @param fiberLengthM   path length including slack
     * @param splitterRatios outputs of each splitter on the path (e.g. [8, 4])
     * @param cableCount     cable segments on the path (each joint is a splice, plus one at each end)
     */
    public static Result compute(Settings s, double fiberLengthM, List<Integer> splitterRatios, int cableCount) {
        double fiber = fiberLengthM / 1000.0 * s.attenuationDbPerKm();
        double splitters = splitterRatios.stream().mapToDouble(LossBudget::splitterLoss).sum();
        // OLT + ONT patch connectors, plus in/out connectors at each splitter.
        int connectors = 2 + 2 * splitterRatios.size();
        int splices = cableCount + 1;
        double connectorLoss = connectors * s.connectorLossDb();
        double spliceLoss = splices * s.spliceLossDb();
        double total = fiber + splitters + connectorLoss + spliceLoss;
        double headroom = s.budgetDb() - total;
        Status status = headroom < 0 ? Status.FAIL : headroom < s.marginDb() ? Status.MARGINAL : Status.PASS;
        return new Result(r2(fiber), r2(splitters), r2(connectorLoss), r2(spliceLoss), r2(total), r2(headroom), status);
    }

    /** "1:8" → 8; anything else → empty. */
    public static java.util.OptionalInt outputs(String ratio) {
        if (ratio == null || !ratio.startsWith("1:")) {
            return java.util.OptionalInt.empty();
        }
        try {
            int n = Integer.parseInt(ratio.substring(2));
            return n > 0 ? java.util.OptionalInt.of(n) : java.util.OptionalInt.empty();
        } catch (NumberFormatException e) {
            return java.util.OptionalInt.empty();
        }
    }

    private static double r2(double v) {
        return Math.round(v * 100) / 100.0;
    }
}
