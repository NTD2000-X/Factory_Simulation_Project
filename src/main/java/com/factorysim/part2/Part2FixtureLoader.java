package com.factorysim.part2;

import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [M2-1.1] Classpath fixture loader for Member 2's demo_small JSON resources
 * (orders_sample.json and trips_sample.json) so M1, M2, and M3 can run standalone demos.
 */
public final class Part2FixtureLoader {
    public record LoadedOrder(Order order, boolean rush) {}

    private Part2FixtureLoader() {}

    public static List<LoadedOrder> loadOrderRecords(String resourcePath) {
        JsonObject root = readJsonResource(resourcePath);
        List<LoadedOrder> result = new ArrayList<>();

        for (JsonElement el : root.getAsJsonArray("orders")) {
            JsonObject obj = el.getAsJsonObject();
            List<OrderLine> lines = new ArrayList<>();
            JsonArray lineArr = obj.getAsJsonArray("lines");
            for (JsonElement le : lineArr) {
                JsonObject lo = le.getAsJsonObject();
                lines.add(new OrderLine(lo.get("sku").getAsString(), lo.get("qty").getAsInt()));
            }
            Order order = new Order(
                    obj.get("orderId").getAsString(),
                    obj.get("arrivalTick").getAsInt(),
                    obj.get("deadlineTick").getAsInt(),
                    obj.get("destNodeId").getAsInt(),
                    obj.get("priorityValue").getAsDouble(),
                    obj.get("totalWeight").getAsInt(),
                    obj.get("totalVolume").getAsInt(),
                    lines
            );
            boolean rush = obj.has("rush") && obj.get("rush").getAsBoolean();
            result.add(new LoadedOrder(order, rush));
        }
        return result;
    }

    public static List<Order> loadOrders(String resourcePath) {
        return loadOrderRecords(resourcePath).stream().map(LoadedOrder::order).toList();
    }

    public static List<Trip> loadTrips(String tripsResourcePath, String ordersResourcePath, int depotNodeId) {
        Map<String, Order> ordersById = new HashMap<>();
        for (Order o : loadOrders(ordersResourcePath)) {
            ordersById.put(o.getOrderId(), o);
        }

        JsonObject root = readJsonResource(tripsResourcePath);
        List<Trip> trips = new ArrayList<>();
        for (JsonElement el : root.getAsJsonArray("trips")) {
            JsonObject obj = el.getAsJsonObject();
            String tripId = obj.get("tripId").getAsString();
            String carId = obj.get("carId").getAsString();
            int weightCap = obj.get("weightCap").getAsInt();
            int volumeCap = obj.get("volumeCap").getAsInt();
            int dispatchTick = obj.get("dispatchTick").getAsInt();

            Vehicle vehicle = new Vehicle(carId, weightCap, volumeCap, depotNodeId);
            List<Order> assigned = new ArrayList<>();
            double totalVal = 0.0;
            int totalWt = 0;

            JsonArray orderIds = obj.getAsJsonArray("orderIds");
            JsonArray destNodes = obj.getAsJsonArray("destNodeIds");
            for (int i = 0; i < orderIds.size(); i++) {
                String oid = orderIds.get(i).getAsString();
                Order o = ordersById.get(oid);
                if (o == null) {
                    int dest = destNodes.get(i).getAsInt();
                    o = new Order(oid, dispatchTick, dispatchTick + 100, dest, 50.0, 5, 4, List.of());
                }
                assigned.add(o);
                totalVal += o.getPriorityValue();
                totalWt += o.getTotalWeight();
            }
            trips.add(new Trip(tripId, vehicle, assigned, dispatchTick, totalVal, totalWt));
        }
        return trips;
    }

    private static JsonObject readJsonResource(String resourcePath) {
        InputStream stream = Part2FixtureLoader.class.getResourceAsStream(resourcePath);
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
