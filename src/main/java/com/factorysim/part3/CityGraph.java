package com.factorysim.part3;

import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.CityNode;
import com.factorysim.core.model.TramLine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** [M3-1.1] Directed weighted adjacency list graph with graphEventVersion tracking. */
public class CityGraph {
    private final int depotNodeId;
    private final double maxSpeedMps;
    private final Map<Integer, CityNode> nodesById = new HashMap<>();
    private final Map<Integer, CityEdge> edgesById = new HashMap<>();
    private final Map<Integer, List<CityEdge>> adj = new HashMap<>();
    private final List<TramLine> tramLines;
    private int graphEventVersion = 0;

    public CityGraph(int depotNodeId, double maxSpeedMps, List<CityNode> nodes,
                     List<CityEdge> edges, List<TramLine> tramLines) {
        this.depotNodeId = depotNodeId;
        this.maxSpeedMps = maxSpeedMps;
        this.tramLines = tramLines != null ? new ArrayList<>(tramLines) : new ArrayList<>();

        if (nodes != null) {
            for (CityNode n : nodes) {
                nodesById.put(n.id(), n);
                adj.putIfAbsent(n.id(), new ArrayList<>());
            }
        }
        if (edges != null) {
            for (CityEdge e : edges) {
                edgesById.put(e.getId(), e);
                adj.computeIfAbsent(e.getFrom(), k -> new ArrayList<>()).add(e);
            }
        }
    }

    public int getDepotNodeId() { return depotNodeId; }
    public double getMaxSpeedMps() { return maxSpeedMps; }
    public CityNode getNode(int id) { return nodesById.get(id); }
    public CityEdge getEdge(int id) { return edgesById.get(id); }

    public List<CityEdge> outgoing(int nodeId) {
        List<CityEdge> list = adj.get(nodeId);
        return list == null ? Collections.emptyList() : Collections.unmodifiableList(list);
    }

    public Map<Integer, CityNode> getNodes() { return Collections.unmodifiableMap(nodesById); }
    public Map<Integer, CityEdge> getEdges() { return Collections.unmodifiableMap(edgesById); }
    public List<TramLine> getTramLines() { return Collections.unmodifiableList(tramLines); }
    public int getGraphEventVersion() { return graphEventVersion; }
    public void bumpEventVersion() { graphEventVersion++; }
}