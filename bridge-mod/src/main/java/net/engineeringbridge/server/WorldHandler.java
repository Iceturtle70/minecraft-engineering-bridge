package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.world.WorldActionResult;
import net.engineeringbridge.world.WorldController;
import net.engineeringbridge.world.WorldSummary;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class WorldHandler implements HttpHandler {
    private final WorldController worldController;

    public WorldHandler(WorldController worldController) {
        this.worldController = worldController;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/v1/worlds".equals(path)) {
            if ("GET".equals(method)) {
                handleListWorlds(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else if ("/api/v1/world/join".equals(path)) {
            if ("POST".equals(method)) {
                handleJoinWorld(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else if ("/api/v1/world/leave".equals(path)) {
            if ("POST".equals(method)) {
                handleLeaveWorld(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else {
            exchange.sendResponseHeaders(404, -1);
        }
    }

    private void handleListWorlds(HttpExchange exchange) throws IOException {
        List<WorldSummary> worlds = worldController.listWorlds();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"total\":").append(worlds.size()).append(",\"worlds\":[");
        for (int i = 0; i < worlds.size(); i++) {
            if (i > 0) sb.append(",");
            WorldSummary w = worlds.get(i);
            sb.append("{")
              .append("\"name\":\"").append(escape(w.name())).append("\",")
              .append("\"display_name\":\"").append(escape(w.displayName())).append("\",")
              .append("\"last_played_epoch_ms\":").append(w.lastPlayedEpochMs()).append(",")
              .append("\"version\":\"").append(escape(w.version())).append("\",")
              .append("\"requires_conversion\":").append(w.requiresConversion())
              .append("}");
        }
        sb.append("],\"current_world\":").append(worldController.getCurrentWorldName() == null ? "null" : "\"" + escape(worldController.getCurrentWorldName()) + "\"")
          .append(",\"in_world\":").append(worldController.isInWorld())
          .append(",\"is_ready\":").append(worldController.isWorldReady())
          .append(",\"status\":\"VERIFIED\"}");

        sendResponse(exchange, 200, sb.toString());
    }

    private void handleJoinWorld(HttpExchange exchange) throws IOException {
        String body;
        try (InputStream is = exchange.getRequestBody()) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        if (body.isBlank() || !body.trim().startsWith("{")) {
            sendResponse(exchange, 400, "{\"error\":\"Malformed JSON: Expected JSON body with 'world_name' or 'server_address'.\"}");
            return;
        }

        String worldName = extractField(body, "world_name");
        String serverAddress = extractField(body, "server_address");

        if ((worldName == null || worldName.isBlank()) && (serverAddress == null || serverAddress.isBlank())) {
            sendResponse(exchange, 400, "{\"error\":\"Either 'world_name' (singleplayer) or 'server_address' (multiplayer) must be provided.\"}");
            return;
        }

        WorldActionResult result = worldController.joinWorld(worldName, serverAddress);
        if (!result.success()) {
            sendResponse(exchange, 400, "{\"success\":false,\"error\":\"" + escape(result.error()) + "\"}");
            return;
        }

        String json = String.format(
            "{\"success\":true,\"action\":\"%s\",\"target\":\"%s\",\"status\":\"%s\",\"in_world\":%b,\"is_ready\":%b}",
            result.action(),
            escape(result.worldName()),
            result.status(),
            worldController.isInWorld(),
            worldController.isWorldReady()
        );
        sendResponse(exchange, 200, json);
    }

    private void handleLeaveWorld(HttpExchange exchange) throws IOException {
        WorldActionResult result = worldController.leaveWorld();
        if (!result.success()) {
            sendResponse(exchange, 400, "{\"success\":false,\"error\":\"" + escape(result.error()) + "\"}");
            return;
        }

        String json = String.format(
            "{\"success\":true,\"action\":\"%s\",\"previous_world\":%s,\"status\":\"%s\",\"in_world\":false}",
            result.action(),
            result.worldName() == null ? "null" : "\"" + escape(result.worldName()) + "\"",
            result.status()
        );
        sendResponse(exchange, 200, json);
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String responseJson) throws IOException {
        byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String extractField(String json, String field) {
        String key = "\"" + field + "\"";
        int idx = json.indexOf(key);
        if (idx == -1) return null;
        int colon = json.indexOf(":", idx + key.length());
        if (colon == -1) return null;
        int startQuote = json.indexOf("\"", colon + 1);
        if (startQuote == -1) return null;
        int endQuote = json.indexOf("\"", startQuote + 1);
        if (endQuote == -1) return null;
        return json.substring(startQuote + 1, endQuote).trim();
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
