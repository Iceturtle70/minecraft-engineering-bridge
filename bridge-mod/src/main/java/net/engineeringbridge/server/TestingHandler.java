package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.gameplay.GameplayController;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.snapshot.TemporalHistoryResponse;
import net.engineeringbridge.snapshot.TemporalStateSnapshot;
import net.engineeringbridge.testing.AssertionPayloads;
import net.engineeringbridge.testing.TestFixturePayloads;
import net.engineeringbridge.world.perception.ContainerSlotSummary;
import net.engineeringbridge.world.perception.EntityInspectionSummary;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class TestingHandler implements HttpHandler {
    private final MinecraftAdapter adapter;
    private final GameplayController gameplayController;

    public TestingHandler(MinecraftAdapter adapter) {
        this.adapter = adapter != null ? adapter : MinecraftAdapterFactory.getAdapter();
        this.gameplayController = new GameplayController(this.adapter);
    }

    public TestingHandler() {
        this(MinecraftAdapterFactory.getAdapter());
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        try {
            switch (path) {
                case "/api/v1/testing/fixture/setup" -> handleFixtureSetup(exchange);
                case "/api/v1/testing/fixture/cleanup" -> handleFixtureCleanup(exchange);
                case "/api/v1/testing/assert" -> handleAssert(exchange);
                case "/api/v1/testing/snapshot" -> handleSnapshot(exchange);
                case "/api/v1/testing/history" -> handleHistory(exchange);
                case "/api/v1/testing/tick" -> handleTickControl(exchange);
                default -> sendResponse(exchange, 404, "{\"error\":\"Unknown testing endpoint\"}");
            }
        } catch (SecurityException se) {
            sendResponse(exchange, 403, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + escapeJson(se.getMessage()) + "\"}");
        } catch (Exception e) {
            e.printStackTrace();
            sendResponse(exchange, 500, "{\"error\":\"Internal server error: " + escapeJson(e.getMessage()) + "\"}");
        }
    }

    private void handleFixtureSetup(HttpExchange exchange) throws IOException {
        Map<String, String> body = parseJsonMap(readRequestBody(exchange));
        String fixtureId = body.getOrDefault("fixture_id", body.getOrDefault("fixtureId", "fixture_" + System.currentTimeMillis()));
        Double health = body.containsKey("player_health") ? Double.valueOf(body.get("player_health")) : (body.containsKey("playerHealth") ? Double.valueOf(body.get("playerHealth")) : null);
        Integer hunger = body.containsKey("player_hunger") ? Integer.valueOf(body.get("player_hunger")) : (body.containsKey("playerHunger") ? Integer.valueOf(body.get("playerHunger")) : null);
        Boolean clearInv = body.containsKey("clear_inventory") ? Boolean.valueOf(body.get("clear_inventory")) : (body.containsKey("clearInventory") ? Boolean.valueOf(body.get("clearInventory")) : null);

        TestFixturePayloads.TestFixtureResult res = adapter.setupTestFixture(
            new TestFixturePayloads.TestFixtureSetupRequest(fixtureId, health, hunger, clearInv, List.of(), Map.of(), List.of(), List.of())
        );

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"fixture_id\":\"").append(escapeJson(res.fixtureId())).append("\",");
        sb.append("\"applied\":").append(res.applied()).append(",");
        sb.append("\"message\":\"").append(escapeJson(res.message())).append("\",");
        sb.append("\"spawned_entity_uuids\":[");
        for (int i = 0; i < res.spawnedEntityUuids().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(res.spawnedEntityUuids().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"modified_block_positions\":[");
        for (int i = 0; i < res.modifiedBlockPositions().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(res.modifiedBlockPositions().get(i).toJson());
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");

        sendResponse(exchange, 200, sb.toString());
    }

    private void handleFixtureCleanup(HttpExchange exchange) throws IOException {
        Map<String, String> body = parseJsonMap(readRequestBody(exchange));
        String fixtureId = body.getOrDefault("fixture_id", body.getOrDefault("fixtureId", "fixture_0"));

        TestFixturePayloads.TestFixtureResult res = adapter.cleanupTestFixture(
            new TestFixturePayloads.TestFixtureCleanupRequest(fixtureId, true, true, true)
        );

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"fixture_id\":\"").append(escapeJson(res.fixtureId())).append("\",");
        sb.append("\"applied\":").append(res.applied()).append(",");
        sb.append("\"message\":\"").append(escapeJson(res.message())).append("\",");
        sb.append("\"spawned_entity_uuids\":[],\"modified_block_positions\":[],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");

        sendResponse(exchange, 200, sb.toString());
    }

    private void handleAssert(HttpExchange exchange) throws IOException {
        Map<String, String> body = parseJsonMap(readRequestBody(exchange));
        String type = body.getOrDefault("assertion_type", body.getOrDefault("assertionType", "STATE"));
        String target = body.getOrDefault("target", "player.health");
        String expected = body.getOrDefault("expected_value", body.getOrDefault("expectedValue", "20.0"));
        String op = body.getOrDefault("comparison_op", body.getOrDefault("comparisonOp", "EQUALS"));
        Double tol = body.containsKey("tolerance") ? Double.valueOf(body.get("tolerance")) : null;
        Long timeout = body.containsKey("timeout_ticks") ? Long.valueOf(body.get("timeout_ticks")) : (body.containsKey("timeoutTicks") ? Long.valueOf(body.get("timeoutTicks")) : 20L);

        AssertionPayloads.AssertionResult res = adapter.evaluateAssertion(
            new AssertionPayloads.AssertionRequest(type, target, expected, op, tol, timeout)
        );

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"assertion_type\":\"").append(escapeJson(res.assertionType())).append("\",");
        sb.append("\"target\":\"").append(escapeJson(res.target())).append("\",");
        sb.append("\"passed\":").append(res.passed()).append(",");
        sb.append("\"actual_value\":\"").append(escapeJson(res.actualValue())).append("\",");
        sb.append("\"expected_value\":\"").append(escapeJson(res.expectedValue())).append("\",");
        sb.append("\"comparison_op\":\"").append(escapeJson(res.comparisonOp())).append("\",");
        sb.append("\"message\":\"").append(escapeJson(res.message())).append("\",");
        sb.append("\"evaluated_tick\":").append(res.evaluatedTick()).append(",");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");

        sendResponse(exchange, 200, sb.toString());
    }

    private void handleSnapshot(HttpExchange exchange) throws IOException {
        Map<String, String> params = "POST".equalsIgnoreCase(exchange.getRequestMethod())
            ? parseJsonMap(readRequestBody(exchange))
            : parseQueryParams(exchange);

        String snapshotId = params.getOrDefault("snapshotId", "snap_" + System.currentTimeMillis());
        TemporalStateSnapshot res = adapter.captureTemporalSnapshot(snapshotId);

        sendResponse(exchange, 200, serializeSnapshot(res));
    }

    private void handleHistory(HttpExchange exchange) throws IOException {
        Map<String, String> params = "GET".equalsIgnoreCase(exchange.getRequestMethod())
            ? parseQueryParams(exchange)
            : parseJsonMap(readRequestBody(exchange));

        Long since = params.containsKey("sinceTick") ? Long.parseLong(params.get("sinceTick")) : null;
        Integer limit = params.containsKey("limit") ? Integer.parseInt(params.get("limit")) : 50;

        TemporalHistoryResponse res = adapter.getTemporalHistory(since, limit);

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"timeline_id\":\"").append(escapeJson(res.timelineId())).append("\",");
        sb.append("\"start_tick\":").append(res.startTick()).append(",");
        sb.append("\"end_tick\":").append(res.endTick()).append(",");
        sb.append("\"snapshots_count\":").append(res.snapshotsCount()).append(",");
        sb.append("\"snapshots\":[");
        for (int i = 0; i < res.snapshots().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeSnapshot(res.snapshots().get(i)));
        }
        sb.append("],");
        sb.append("\"deltas\":[");
        for (int i = 0; i < res.deltas().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("{");
            int dj = 0;
            for (var entry : res.deltas().get(i).entrySet()) {
                if (dj++ > 0) sb.append(",");
                sb.append("\"").append(escapeJson(entry.getKey())).append("\":\"").append(escapeJson(entry.getValue())).append("\"");
            }
            sb.append("}");
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");

        sendResponse(exchange, 200, sb.toString());
    }

    private void handleTickControl(HttpExchange exchange) throws IOException {
        Map<String, Object> json = SimpleJsonParser.parseObject(readRequestBody(exchange));
        String action = SimpleJsonParser.getString(json, "action");
        if (action == null || action.isBlank()) {
            action = "STATUS";
        }
        boolean isMutating = !"STATUS".equalsIgnoreCase(action);
        if (isMutating) {
            boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
            gameplayController.validateMutationPermission(allowMutations);
        }
        int ticks = SimpleJsonParser.getInt(json, "ticks", 1);
        float rate = SimpleJsonParser.getFloat(json, "rate", 20.0f);
        boolean wait = SimpleJsonParser.getBoolean(json, "wait", true);
        var res = adapter.controlTicks(action, ticks, rate, wait);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", res.success() ? "OK" : "FAILED");
        out.put("success", res.success());
        out.put("action", res.action());
        out.put("frozen", res.frozen());
        out.put("stepping", res.stepping());
        out.put("sprinting", res.sprinting());
        out.put("tick_rate", res.tickRate());
        out.put("world_time", res.worldTime());
        out.put("ticks_advanced", res.ticksAdvanced());
        if (res.message() != null) out.put("message", res.message());
        if (res.error() != null) out.put("error", res.error());
        sendResponse(exchange, res.success() ? 200 : 400, SimpleJsonParser.toJson(out));
    }

    private String serializeSnapshot(TemporalStateSnapshot s) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"snapshot_id\":\"").append(escapeJson(s.snapshotId())).append("\",");
        sb.append("\"timestamp\":").append(s.timestamp()).append(",");
        sb.append("\"tick\":").append(s.tick()).append(",");
        sb.append("\"player\":").append(s.player() != null ? PerceptionHandler.serializePlayerPerception(s.player()) : "null").append(",");
        sb.append("\"active_screen_title\":").append(s.activeScreenTitle() != null ? "\"" + escapeJson(s.activeScreenTitle()) + "\"" : "null").append(",");
        sb.append("\"inventory\":[");
        for (int i = 0; i < s.inventory().size(); i++) {
            if (i > 0) sb.append(",");
            ContainerSlotSummary sl = s.inventory().get(i);
            sb.append("{")
                .append("\"slot\":").append(sl.slot()).append(",")
                .append("\"item_id\":\"").append(escapeJson(sl.itemId())).append("\",")
                .append("\"count\":").append(sl.count()).append(",")
                .append("\"max_count\":").append(sl.maxCount())
                .append("}");
        }
        sb.append("],");
        sb.append("\"nearby_entities\":[");
        for (int i = 0; i < s.nearbyEntities().size(); i++) {
            if (i > 0) sb.append(",");
            EntityInspectionSummary e = s.nearbyEntities().get(i);
            sb.append(PerceptionHandler.serializeEntity(e));
        }
        sb.append("],");
        sb.append("\"extra_metrics\":{");
        int mj = 0;
        for (var entry : s.extraMetrics().entrySet()) {
            if (mj++ > 0) sb.append(",");
            sb.append("\"").append(escapeJson(entry.getKey())).append("\":\"").append(escapeJson(entry.getValue())).append("\"");
        }
        sb.append("},");
        sb.append("\"metadata\":").append(s.metadata().toJson());
        sb.append("}");
        return sb.toString();
    }

    private Map<String, String> parseQueryParams(HttpExchange exchange) {
        Map<String, String> params = new HashMap<>();
        String query = exchange.getRequestURI().getQuery();
        if (query != null && !query.isBlank()) {
            for (String pair : query.split("&")) {
                int eq = pair.indexOf('=');
                if (eq > 0) {
                    params.put(pair.substring(0, eq), pair.substring(eq + 1));
                }
            }
        }
        return params;
    }

    private String readRequestBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private Map<String, String> parseJsonMap(String json) {
        Map<String, String> map = new HashMap<>();
        if (json == null || json.isBlank()) return map;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"([a-zA-Z0-9_]+)\"\\s*:\\s*(\"([^\"]*)\"|(-?[0-9]+(?:\\.[0-9]+)?)|true|false|null)").matcher(json);
        while (m.find()) {
            String key = m.group(1);
            String val = m.group(3) != null ? m.group(3) : m.group(2);
            if (val != null && !"null".equalsIgnoreCase(val)) {
                map.put(key, val);
            }
        }
        return map;
    }

    private void sendResponse(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }
}
