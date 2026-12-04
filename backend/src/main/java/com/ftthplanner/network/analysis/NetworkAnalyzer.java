package com.ftthplanner.network.analysis;

import com.ftthplanner.network.analysis.AnalysisResult.CustomerPath;
import com.ftthplanner.network.analysis.AnalysisResult.Issue;
import com.ftthplanner.network.analysis.AnalysisResult.Severity;
import com.ftthplanner.network.analysis.AnalysisResult.SplitterRef;
import com.ftthplanner.network.analysis.NetworkModel.AssetNode;
import com.ftthplanner.network.analysis.NetworkModel.CableEdge;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;

/**
 * Pure network check (no database): builds a graph of assets connected by cables, finds each
 * customer's shortest fiber path from any OLT (multi-source Dijkstra), then derives the splitter
 * cascade and the optical loss budget along that path.
 *
 * <p>Modelling rules:
 * <ul>
 *   <li>A splitter inside a container (FDT/FAT/closure) is joined to it by a zero-length internal link.</li>
 *   <li>A "site" is a container with its splitters. A customer's path passes <em>one</em> splitter per
 *       site: the splitter the path actually traverses, else the site's largest one (conservative).</li>
 *   <li>Ducts carry no fiber and are ignored.</li>
 * </ul>
 */
public final class NetworkAnalyzer {

    private record Edge(UUID to, double weight, CableEdge cable) {}

    private record Visit(UUID node, double dist) {}

    private NetworkAnalyzer() {}

    public static AnalysisResult analyze(NetworkModel model, LossBudget.Settings s) {
        Map<UUID, AssetNode> assets = new LinkedHashMap<>();
        model.assets().forEach(a -> assets.put(a.id(), a));
        Map<UUID, List<Edge>> adj = new HashMap<>();
        Map<UUID, List<AssetNode>> splittersBySite = new HashMap<>();
        List<Issue> issues = new ArrayList<>();

        // --- graph ---------------------------------------------------------------
        for (CableEdge c : model.cables()) {
            if (c.fromId() == null) {
                issues.add(new Issue(Severity.WARNING, "CABLE_END_UNCONNECTED",
                        "The start of " + c.label() + " isn't connected to any asset.", "cables", c.id(),
                        c.start()[0], c.start()[1]));
            }
            if (c.toId() == null) {
                issues.add(new Issue(Severity.WARNING, "CABLE_END_UNCONNECTED",
                        "The end of " + c.label() + " isn't connected to any asset.", "cables", c.id(),
                        c.end()[0], c.end()[1]));
            }
            if (c.fromId() != null && c.toId() != null && !c.fromId().equals(c.toId())
                    && assets.containsKey(c.fromId()) && assets.containsKey(c.toId())) {
                link(adj, c.fromId(), c.toId(), c.fiberLengthM(), c);
            }
        }
        for (AssetNode a : assets.values()) {
            if (a.parentId() != null && assets.containsKey(a.parentId())) {
                link(adj, a.id(), a.parentId(), 0, null);
            }
            if (a.is("SPLITTER")) {
                splittersBySite.computeIfAbsent(siteOf(a, assets), k -> new ArrayList<>()).add(a);
            }
        }

        // --- shortest paths from every OLT ----------------------------------------
        Map<UUID, Double> dist = new HashMap<>();
        Map<UUID, UUID> prevNode = new HashMap<>();
        Map<UUID, CableEdge> prevCable = new HashMap<>();
        Map<UUID, UUID> sourceOlt = new HashMap<>();
        PriorityQueue<Visit> queue = new PriorityQueue<>(Comparator.comparingDouble(Visit::dist));
        for (AssetNode a : assets.values()) {
            if (a.is("OLT")) {
                dist.put(a.id(), 0.0);
                sourceOlt.put(a.id(), a.id());
                queue.add(new Visit(a.id(), 0));
            }
        }
        if (queue.isEmpty() && !assets.isEmpty()) {
            issues.add(new Issue(Severity.ERROR, "NO_OLT", "The project has no OLT, so no customer can be served.",
                    null, null, 0, 0));
        }
        while (!queue.isEmpty()) {
            Visit v = queue.poll();
            if (v.dist() > dist.getOrDefault(v.node(), Double.MAX_VALUE)) {
                continue; // stale entry
            }
            for (Edge e : adj.getOrDefault(v.node(), List.of())) {
                double nd = v.dist() + e.weight();
                if (nd < dist.getOrDefault(e.to(), Double.MAX_VALUE)) {
                    dist.put(e.to(), nd);
                    prevNode.put(e.to(), v.node());
                    if (e.cable() != null) {
                        prevCable.put(e.to(), e.cable());
                    } else {
                        prevCable.remove(e.to());
                    }
                    sourceOlt.put(e.to(), sourceOlt.get(v.node()));
                    queue.add(new Visit(e.to(), nd));
                }
            }
        }

        // --- customers ------------------------------------------------------------
        List<CustomerPath> paths = new ArrayList<>();
        Map<UUID, Set<UUID>> splitterLoad = new HashMap<>();
        for (AssetNode cust : assets.values()) {
            if (!cust.is("CUSTOMER")) {
                continue;
            }
            if (!dist.containsKey(cust.id())) {
                issues.add(new Issue(Severity.ERROR, "CUSTOMER_UNREACHABLE",
                        cust.label() + " has no fiber path to an OLT.", "assets", cust.id(), cust.lon(), cust.lat()));
                continue;
            }
            // Walk back to the OLT.
            List<UUID> nodes = new ArrayList<>();
            int cableCount = 0;
            for (UUID n = cust.id(); n != null; n = prevNode.get(n)) {
                nodes.add(0, n);
                if (prevCable.containsKey(n)) {
                    cableCount++;
                }
            }
            List<AssetNode> cascade = cascade(nodes, assets, splittersBySite);
            List<Integer> ratios = new ArrayList<>();
            List<SplitterRef> refs = new ArrayList<>();
            for (AssetNode sp : cascade) {
                LossBudget.outputs(sp.splitterRatio()).ifPresent(ratios::add);
                refs.add(new SplitterRef(sp.id(), sp.label(), sp.splitterRatio()));
            }
            int totalSplit = ratios.stream().reduce(1, (a, b) -> a * b);
            LossBudget.Result loss = LossBudget.compute(s, dist.get(cust.id()), ratios, cableCount);
            int homes = cust.homesCount() == null ? 1 : cust.homesCount();
            paths.add(new CustomerPath(cust.id(), cust.label(), homes, sourceOlt.get(cust.id()),
                    Math.round(dist.get(cust.id()) * 10) / 10.0, cableCount, refs,
                    ratios.isEmpty() ? "1:1" : "1:" + totalSplit, loss, cust.lon(), cust.lat()));

            // Each splitter's next hop on this path (next splitter, or the customer itself).
            for (int i = 0; i < cascade.size(); i++) {
                UUID next = i + 1 < cascade.size() ? cascade.get(i + 1).id() : cust.id();
                splitterLoad.computeIfAbsent(cascade.get(i).id(), k -> new LinkedHashSet<>()).add(next);
            }

            if (totalSplit > s.maxSplit()) {
                issues.add(new Issue(Severity.ERROR, "SPLIT_TOO_HIGH", cust.label() + ": total split 1:" + totalSplit
                        + " exceeds the 1:" + s.maxSplit() + " limit.", "assets", cust.id(), cust.lon(), cust.lat()));
            }
            if (cascade.size() > s.maxCascadeLevels()) {
                issues.add(new Issue(Severity.WARNING, "CASCADE_TOO_DEEP", cust.label() + " passes " + cascade.size()
                        + " splitter levels (max " + s.maxCascadeLevels() + ").", "assets", cust.id(), cust.lon(),
                        cust.lat()));
            }
            if (cascade.isEmpty()) {
                issues.add(new Issue(Severity.WARNING, "NO_SPLITTER", cust.label()
                        + " is connected without any splitter (point-to-point).", "assets", cust.id(), cust.lon(),
                        cust.lat()));
            }
            if (loss.status() == LossBudget.Status.FAIL) {
                issues.add(new Issue(Severity.ERROR, "LOSS_BUDGET_EXCEEDED", cust.label() + ": " + loss.totalDb()
                        + " dB exceeds the " + s.budgetDb() + " dB budget.", "assets", cust.id(), cust.lon(), cust.lat()));
            } else if (loss.status() == LossBudget.Status.MARGINAL) {
                issues.add(new Issue(Severity.WARNING, "LOSS_MARGIN_LOW", cust.label() + ": only " + loss.headroomDb()
                        + " dB headroom (want ≥ " + s.marginDb() + " dB).", "assets", cust.id(), cust.lon(), cust.lat()));
            }
        }

        // --- splitter overload & unreachable equipment ----------------------------
        for (var entry : splitterLoad.entrySet()) {
            AssetNode sp = assets.get(entry.getKey());
            int outputs = LossBudget.outputs(sp.splitterRatio()).orElse(Integer.MAX_VALUE);
            if (entry.getValue().size() > outputs) {
                issues.add(new Issue(Severity.ERROR, "SPLITTER_OVERLOADED", sp.label() + " (" + sp.splitterRatio()
                        + ") feeds " + entry.getValue().size() + " outputs.", "assets", sp.id(), sp.lon(), sp.lat()));
            }
        }
        for (AssetNode a : assets.values()) {
            if ((a.is("FDT") || a.is("FAT") || a.is("SPLITTER")) && !dist.containsKey(a.id())) {
                issues.add(new Issue(Severity.WARNING, "ASSET_UNREACHABLE", a.label() + " isn't connected to an OLT.",
                        "assets", a.id(), a.lon(), a.lat()));
            }
        }

        paths.sort(Comparator.comparingDouble((CustomerPath p) -> p.loss().totalDb()).reversed());
        issues.sort(Comparator.comparing(Issue::severity));
        int pass = (int) paths.stream().filter(p -> p.loss().status() == LossBudget.Status.PASS).count();
        int marginal = (int) paths.stream().filter(p -> p.loss().status() == LossBudget.Status.MARGINAL).count();
        int customers = (int) assets.values().stream().filter(a -> a.is("CUSTOMER")).count();
        var summary = new AnalysisResult.Summary(customers, paths.size(), pass, marginal,
                paths.size() - pass - marginal,
                paths.isEmpty() ? null : paths.get(0).loss().totalDb(),
                (int) issues.stream().filter(i -> i.severity() == Severity.ERROR).count(),
                (int) issues.stream().filter(i -> i.severity() == Severity.WARNING).count());
        return new AnalysisResult(s, summary, paths, issues);
    }

    /** One splitter per site along the path, in order from the OLT. */
    private static List<AssetNode> cascade(List<UUID> path, Map<UUID, AssetNode> assets,
            Map<UUID, List<AssetNode>> splittersBySite) {
        Set<UUID> onPath = new HashSet<>(path);
        Set<UUID> seenSites = new HashSet<>();
        List<AssetNode> out = new ArrayList<>();
        for (UUID id : path) {
            AssetNode n = assets.get(id);
            UUID site = siteOf(n, assets);
            if (!seenSites.add(site)) {
                continue;
            }
            List<AssetNode> candidates = splittersBySite.getOrDefault(site, List.of());
            candidates.stream()
                    .filter(sp -> onPath.contains(sp.id()))
                    .findFirst()
                    .or(() -> candidates.stream().max(Comparator.comparingInt(
                            sp -> LossBudget.outputs(sp.splitterRatio()).orElse(0))))
                    .ifPresent(out::add);
        }
        return out;
    }

    private static UUID siteOf(AssetNode n, Map<UUID, AssetNode> assets) {
        return n.parentId() != null && assets.containsKey(n.parentId()) ? n.parentId() : n.id();
    }

    private static void link(Map<UUID, List<Edge>> adj, UUID a, UUID b, double w, CableEdge c) {
        adj.computeIfAbsent(a, k -> new ArrayList<>()).add(new Edge(b, w, c));
        adj.computeIfAbsent(b, k -> new ArrayList<>()).add(new Edge(a, w, c));
    }
}
