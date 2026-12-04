package com.ftthplanner.network.analysis;

import java.util.List;
import java.util.UUID;

/** The parts of a project's network the analysis needs: assets as nodes, cables as edges. */
public record NetworkModel(List<AssetNode> assets, List<CableEdge> cables) {

    /**
     * @param splitterRatio "1:N" for splitters, else null
     * @param parentId      container this asset sits in (splitter inside an FDT), or null
     */
    public record AssetNode(UUID id, String type, String label, String splitterRatio, UUID parentId,
            Integer homesCount, double lon, double lat) {

        public boolean is(String t) {
            return t.equals(type);
        }
    }

    /** @param fromId / toId asset at each end (null = not connected) */
    public record CableEdge(UUID id, String type, String label, UUID fromId, UUID toId, double lengthM,
            double slackM, double[] start, double[] end) {

        public double fiberLengthM() {
            return lengthM + slackM;
        }
    }
}
