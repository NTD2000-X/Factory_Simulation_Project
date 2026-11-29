package com.factorysim.core.io;

import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.CityNode;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.TramLine;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part3.CityGraph;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Loads warehouse_layout.json, catalog_and_cargo.csv, orders_sample.json, and city_graph.json. */
public final class ScenarioLoader {
    private ScenarioLoader() {}

    public static WarehouseGrid loadWarehouse(String resourcePath) {
        JsonObject root = readJsonResource(resourcePath);
        int rows = root.get("rows").getAsInt();
        int cols = root.get("cols").getAsInt();
        JsonObject dockObj = root.getAsJsonObject("dockPos");
        GridPos dock = new GridPos(dockObj.get("row").getAsInt(), dockObj.get("col").getAsInt());

        Set<GridPos> walls = new HashSet<>();
        for (JsonElement el : root.getAsJsonArray("walls")) {
            JsonArray arr = el.getAsJsonArray();
            walls.add(new GridPos(arr.get(0).getAsInt(), arr.get(1).getAsInt()));
        }

        List<ShelfSlot> shelves = new ArrayList<>();
        for (JsonElement el : root.getAsJsonArray("shelves")) {
            JsonObject s = el.getAsJsonObject();
            shelves.add(new ShelfSlot(
                    s.get("slotId").getAsString(),
                    new GridPos(s.get("row").getAsInt(), s.get("col").getAsInt()),
                    new GridPos(s.get("accessRow").getAsInt(), s.get("accessCol").getAsInt()),
                    s.get("zoneId").getAsInt(),
                    s.get("maxCap").getAsInt()
            ));
        }
        return new WarehouseGrid(rows, cols, dock, walls, shelves);
    }

    public static CityGraph loadCityGraph(String resourcePath) {
        JsonObject root = readJsonResource(resourcePath);
        int depotNodeId = root.get("depotNodeId").getAsInt();
        double maxSpeed = root.get("maxSpeedMps").getAsDouble();

        List<CityNode> nodes = new ArrayList<>();
        for (JsonElement el : root.getAsJsonArray("nodes")) {
            JsonObject n = el.getAsJsonObject();
            nodes.add(new CityNode(
                    n.get("id").getAsInt(),
                    n.get("x").getAsDouble(),
                    n.get("y").getAsDouble(),
                    n.get("isDepot").getAsBoolean(),
                    n.get("isTramCrossing").getAsBoolean()
            ));
        }

        List<CityEdge> edges = new ArrayList<>();
        for (JsonElement el : root.getAsJsonArray("edges")) {
            JsonObject e = el.getAsJsonObject();
            edges.add(new CityEdge(
                    e.get("id").getAsInt(),
                    e.get("from").getAsInt(),
                    e.get("to").getAsInt(),
                    e.get("lengthMeters").getAsDouble(),
                    e.get("maxSpeedMps").getAsDouble(),
                    e.get("roadClass").getAsInt()
            ));
        }

        List<TramLine> trams = new ArrayList<>();
        for (JsonElement el : root.getAsJsonArray("trams")) {
            JsonObject t = el.getAsJsonObject();
            List<Integer> crossings = new ArrayList<>();
            for (JsonElement c : t.getAsJsonArray("crossingNodes")) {
                crossings.add(c.getAsInt());
            }
            trams.add(new TramLine(
                    t.get("lineId").getAsString(),
                    crossings,
                    t.get("periodTicks").getAsInt(),
                    t.get("phaseOffset").getAsInt(),
                    t.get("blockDuration").getAsInt()
            ));
        }
        return new CityGraph(depotNodeId, maxSpeed, nodes, edges, trams);
    }

    private static JsonObject readJsonResource(String resourcePath) {
        InputStream stream = ScenarioLoader.class.getResourceAsStream(resourcePath);
        if (stream == null) {
            throw new IllegalArgumentException("Missing classpath resource: " + resourcePath);
        }
        try (InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (Exception e) {
            throw new RuntimeException("Failed to parse JSON resource: " + resourcePath, e);
        }
    }
}
