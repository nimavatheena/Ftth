package com.ftthplanner.network.analysis;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.ftthplanner.network.analysis.AnalysisResult.CustomerPath;
import com.ftthplanner.network.analysis.NetworkModel.AssetNode;
import com.ftthplanner.network.analysis.NetworkModel.CableEdge;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class NetworkAnalyzerTest {

    private final List<AssetNode> assets = new ArrayList<>();
    private final List<CableEdge> cables = new ArrayList<>();

    private UUID asset(String type, String label, String ratio, UUID parent) {
        UUID id = UUID.randomUUID();
        assets.add(new AssetNode(id, type, label, ratio, parent, null, 0, 0));
        return id;
    }

    private UUID cable(String label, UUID from, UUID to, double m) {
        UUID id = UUID.randomUUID();
        cables.add(new CableEdge(id, "FEEDER", label, from, to, m, 0, new double[] {0, 0}, new double[] {1, 1}));
        return id;
    }

    private AnalysisResult run() {
        return NetworkAnalyzer.analyze(new NetworkModel(assets, cables), LossBudget.Settings.defaults());
    }

    /** OLT —4 km— FDT[1:8] —1 km— FAT[1:4] —0.1 km— customer */
    private UUID typicalTree() {
        UUID olt = asset("OLT", "OLT", null, null);
        UUID fdt = asset("FDT", "FDT-1", null, null);
        asset("SPLITTER", "SP-L1", "1:8", fdt);
        UUID fat = asset("FAT", "FAT-1", null, null);
        asset("SPLITTER", "SP-L2", "1:4", fat);
        UUID cust = asset("CUSTOMER", "Home 1", null, null);
        cable("feeder", olt, fdt, 4000);
        cable("distribution", fdt, fat, 1000);
        cable("drop", fat, cust, 100);
        return cust;
    }

    @Test
    void cascadeAndLossBudgetAlongTheShortestPath() {
        typicalTree();
        AnalysisResult r = run();

        assertThat(r.summary().connected()).isEqualTo(1);
        CustomerPath p = r.customers().get(0);
        assertThat(p.pathLengthM()).isEqualTo(5100);
        assertThat(p.cableCount()).isEqualTo(3);
        assertThat(p.splitters()).extracting(AnalysisResult.SplitterRef::label).containsExactly("SP-L1", "SP-L2");
        assertThat(p.totalSplit()).isEqualTo("1:32");
        // 5.1 km × 0.35 + (10.5 + 7.3) + 6 connectors × 0.3 + 4 splices × 0.1 = 1.785 + 17.8 + 1.8 + 0.4
        assertThat(p.loss().totalDb()).isCloseTo(21.79, within(0.01));
        assertThat(p.loss().status()).isEqualTo(LossBudget.Status.PASS);
        assertThat(r.issues()).isEmpty();
    }

    @Test
    void longPathFailsTheBudget() {
        UUID olt = asset("OLT", "OLT", null, null);
        UUID fdt = asset("FDT", "FDT", null, null);
        asset("SPLITTER", "SP", "1:64", fdt);
        UUID cust = asset("CUSTOMER", "Far home", null, null);
        cable("feeder", olt, fdt, 18_000);
        cable("drop", fdt, cust, 500);

        AnalysisResult r = run();
        assertThat(r.customers().get(0).loss().status()).isEqualTo(LossBudget.Status.FAIL);
        assertThat(r.issues()).extracting(AnalysisResult.Issue::code).contains("LOSS_BUDGET_EXCEEDED");
    }

    @Test
    void tooHighSplitAndTooManyLevels() {
        UUID olt = asset("OLT", "OLT", null, null);
        UUID a = asset("FDT", "A", null, null);
        asset("SPLITTER", "S1", "1:8", a);
        UUID b = asset("FAT", "B", null, null);
        asset("SPLITTER", "S2", "1:8", b);
        UUID c = asset("FAT", "C", null, null);
        asset("SPLITTER", "S3", "1:4", c);
        UUID cust = asset("CUSTOMER", "Home", null, null);
        cable("1", olt, a, 100);
        cable("2", a, b, 100);
        cable("3", b, c, 100);
        cable("4", c, cust, 10);

        AnalysisResult r = run();
        assertThat(r.customers().get(0).totalSplit()).isEqualTo("1:256");
        assertThat(r.issues()).extracting(AnalysisResult.Issue::code).contains("SPLIT_TOO_HIGH", "CASCADE_TOO_DEEP");
    }

    @Test
    void splitterOverloadIsDetected() {
        UUID olt = asset("OLT", "OLT", null, null);
        UUID fat = asset("FAT", "FAT", null, null);
        asset("SPLITTER", "SP-2", "1:2", fat);
        cable("feeder", olt, fat, 100);
        for (int i = 0; i < 3; i++) {
            UUID home = asset("CUSTOMER", "Home " + i, null, null);
            cable("drop " + i, fat, home, 20);
        }
        AnalysisResult r = run();
        assertThat(r.issues()).filteredOn(i -> i.code().equals("SPLITTER_OVERLOADED"))
                .singleElement()
                .satisfies(i -> assertThat(i.message()).contains("SP-2 (1:2) feeds 3 outputs"));
    }

    @Test
    void disconnectedPiecesAreReported() {
        typicalTree();
        UUID lonely = asset("CUSTOMER", "Lonely home", null, null);
        cables.add(new CableEdge(UUID.randomUUID(), "DROP", "Loose drop", null, lonely, 30, 0,
                new double[] {8.5, 47.3}, new double[] {8.6, 47.3}));

        AnalysisResult r = run();
        assertThat(r.summary().customers()).isEqualTo(2);
        assertThat(r.summary().connected()).isEqualTo(1);
        assertThat(r.issues()).extracting(AnalysisResult.Issue::code)
                .contains("CUSTOMER_UNREACHABLE", "CABLE_END_UNCONNECTED");
        // Errors are listed before warnings.
        assertThat(r.issues().get(0).severity()).isEqualTo(AnalysisResult.Severity.ERROR);
    }

    @Test
    void picksTheShorterOfTwoRoutes() {
        UUID olt = asset("OLT", "OLT", null, null);
        UUID fat = asset("FAT", "FAT", null, null);
        UUID detour = asset("HANDHOLE", "HH", null, null);
        UUID cust = asset("CUSTOMER", "Home", null, null);
        cable("direct", olt, fat, 1000);
        cable("detour-1", olt, detour, 800);
        cable("detour-2", detour, fat, 800);
        cable("drop", fat, cust, 50);

        assertThat(run().customers().get(0).pathLengthM()).isEqualTo(1050);
    }

    @Test
    void noOltIsAnError() {
        asset("CUSTOMER", "Home", null, null);
        assertThat(run().issues()).extracting(AnalysisResult.Issue::code).contains("NO_OLT", "CUSTOMER_UNREACHABLE");
    }

    @Test
    void splitterLossTable() {
        assertThat(LossBudget.splitterLoss(32)).isEqualTo(17.1);
        assertThat(LossBudget.splitterLoss(3)).isCloseTo(10 * Math.log10(3) + 1, within(1e-9));
        assertThat(LossBudget.outputs("1:16")).hasValue(16);
        assertThat(LossBudget.outputs("bogus")).isEmpty();
    }
}
