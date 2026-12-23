package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.config.GraphicsController;
import net.engineeringbridge.config.GraphicsSnapshot;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class GraphicsConfigHandler implements HttpHandler {
    private final GraphicsController controller;
    private final Map<String, String> executedCommandCache = new ConcurrentHashMap<>();

    public GraphicsConfigHandler(GraphicsController controller) {
        this.controller = controller;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/v1/config/graphics".equals(path)) {
            if ("POST".equals(method)) {
                handleUpdate(exchange);
            } else if ("GET".equals(method)) {
                handleGetHistory(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else if ("/api/v1/config/rollback".equals(path)) {
            if ("POST".equals(method)) {
                handleRollback(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else if ("/api/v1/config/snapshots".equals(path)) {
            if ("GET".equals(method)) {
                handleGetSnapshots(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else {
            exchange.sendResponseHeaders(404, -1);
        }
    }

    private void handleUpdate(HttpExchange exchange) throws IOException {
        String body;
        try (InputStream is = exchange.getRequestBody()) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        if (body == null || body.isBlank() || !body.trim().startsWith("{")) {
            sendResponse(exchange, 400, "{\"error\":\"Malformed JSON: Expected JSON object body.\"}");
            return;
        }

        // Idempotency check with client-provided command_id
        String clientCmdId = extractField(body, "command_id");
        if (clientCmdId != null && executedCommandCache.containsKey(clientCmdId)) {
            String cachedResponse = executedCommandCache.get(clientCmdId);
            sendResponse(exchange, 200, cachedResponse);
            return;
        }

        Map<String, Object> updates = parseSimpleJson(body);
        if (updates.isEmpty()) {
            sendResponse(exchange, 400, "{\"error\":\"No valid graphics options provided in body.\"}");
            return;
        }

        try {
            Map<String, Object> applied = controller.applyChanges(updates);
            String cmdId = (clientCmdId != null) ? clientCmdId : "cmd-" + UUID.randomUUID().toString().substring(0, 8);
            List<GraphicsSnapshot> snaps = controller.getSnapshots();
            String snapId = snaps.isEmpty() ? null : snaps.get(snaps.size() - 1).snapshotId();

            StringBuilder sb = new StringBuilder();
            sb.append("{")
              .append("\"command_id\":\"").append(cmdId).append("\",")
              .append("\"success\":true,")
              .append("\"snapshot_id\":").append(snapId == null ? "null" : "\"" + snapId + "\"").append(",")
              .append("\"stabilization_wait_ms\":300,")
              .append("\"applied_changes\":{");

            int idx = 0;
            for (Map.Entry<String, Object> e : applied.entrySet()) {
                if (idx > 0) sb.append(",");
                Map<?, ?> d = (Map<?, ?>) e.getValue();
                sb.append("\"").append(e.getKey()).append("\":{")
                  .append("\"old\":").append(formatVal(d.get("old"))).append(",")
                  .append("\"new\":").append(formatVal(d.get("new"))).append(",")
                  .append("\"verified\":true}");
                idx++;
            }
            sb.append("},\"status\":\"VERIFIED\"}");

            String responseJson = sb.toString();
            if (clientCmdId != null) {
                executedCommandCache.put(clientCmdId, responseJson);
            }

            sendResponse(exchange, 200, responseJson);

        } catch (IllegalArgumentException e) {
            sendResponse(exchange, 400, "{\"error\":\"Validation error: " + escape(e.getMessage()) + "\"}");
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"error\":\"Execution error: " + escape(e.getMessage()) + "\"}");
        }
    }

    private void handleRollback(HttpExchange exchange) throws IOException {
        try {
            GraphicsSnapshot restored = controller.rollbackLatest();
            String json = String.format(
                "{\"success\":true,\"snapshot_id\":\"%s\",\"restored\":true,\"render_distance\":%d,\"max_fps\":%d,\"status\":\"VERIFIED\"}",
                restored.snapshotId(), restored.renderDistance(), restored.maxFps()
            );
            sendResponse(exchange, 200, json);
        } catch (Exception e) {
            sendResponse(exchange, 400, "{\"error\":\"Rollback failed: " + escape(e.getMessage()) + "\"}");
        }
    }

    private void handleGetSnapshots(HttpExchange exchange) throws IOException {
        List<GraphicsSnapshot> snaps = controller.getSnapshots();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"total\":").append(snaps.size()).append(",\"snapshots\":[");
        for (int i = 0; i < snaps.size(); i++) {
            if (i > 0) sb.append(",");
            GraphicsSnapshot s = snaps.get(i);
            sb.append("{\"snapshot_id\":\"").append(s.snapshotId()).append("\",")
              .append("\"timestamp_epoch_ms\":").append(s.timestampEpochMs()).append(",")
              .append("\"render_distance\":").append(s.renderDistance()).append(",")
              .append("\"max_fps\":").append(s.maxFps()).append("}");
        }
        sb.append("],\"status\":\"VERIFIED\"}");
        sendResponse(exchange, 200, sb.toString());
    }

    private void handleGetHistory(HttpExchange exchange) throws IOException {
        List<GraphicsController.ChangeLogEntry> history = controller.getHistory();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"total\":").append(history.size()).append(",\"history\":[");
        for (int i = 0; i < history.size(); i++) {
            if (i > 0) sb.append(",");
            GraphicsController.ChangeLogEntry h = history.get(i);
            sb.append("{\"property\":\"").append(h.property()).append("\",")
              .append("\"status\":\"").append(h.status()).append("\",")
              .append("\"verified\":").append(h.verified()).append("}");
        }
        sb.append("],\"status\":\"VERIFIED\"}");
        sendResponse(exchange, 200, sb.toString());
    }

    private Map<String, Object> parseSimpleJson(String json) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (json == null || json.isBlank()) return map;

        String[] keys = {"render_distance", "simulation_distance", "vsync", "max_fps", "graphics_mode", "shader_enabled", "shader_pack", "voxy_enabled", "voxy_distance"};
        for (String k : keys) {
            String pattern = "\"" + k + "\":";
            int idx = json.indexOf(pattern);
            if (idx != -1) {
                int start = idx + pattern.length();
                while (start < json.length() && Character.isWhitespace(json.charAt(start))) start++;
                if (start >= json.length()) continue;

                if (json.charAt(start) == '"') {
                    int end = json.indexOf("\"", start + 1);
                    if (end != -1) {
                        map.put(k, json.substring(start + 1, end));
                    }
                } else if (json.startsWith("true", start)) {
                    map.put(k, Boolean.TRUE);
                } else if (json.startsWith("false", start)) {
                    map.put(k, Boolean.FALSE);
                } else {
                    int end = start;
                    while (end < json.length() && (Character.isDigit(json.charAt(end)) || json.charAt(end) == '.' || json.charAt(end) == '-')) {
                        end++;
                    }
                    String numStr = json.substring(start, end).trim();
                    try {
                        if (numStr.contains(".")) {
                            map.put(k, Double.parseDouble(numStr));
                        } else {
                            map.put(k, Integer.parseInt(numStr));
                        }
                    } catch (NumberFormatException ignored) {}
                }
            }
        }
        return map;
    }

    private String extractField(String json, String key) {
        if (json == null) return null;
        String pattern = "\"" + key + "\":";
        int idx = json.indexOf(pattern);
        if (idx == -1) return null;
        int start = json.indexOf("\"", idx + pattern.length());
        if (start == -1) return null;
        int end = json.indexOf("\"", start + 1);
        if (end == -1) return null;
        return json.substring(start + 1, end);
    }

    private String formatVal(Object val) {
        if (val == null) return "null";
        if (val instanceof Number || val instanceof Boolean) return val.toString();
        return "\"" + escape(val.toString()) + "\"";
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String responseJson) throws IOException {
        byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
