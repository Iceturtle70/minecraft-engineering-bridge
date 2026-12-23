package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.inspection.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class InspectionHandler implements HttpHandler {
    private final MinecraftAdapter adapter;

    public InspectionHandler(MinecraftAdapter adapter) {
        this.adapter = adapter != null ? adapter : MinecraftAdapterFactory.getAdapter();
    }

    public InspectionHandler() {
        this(MinecraftAdapterFactory.getAdapter());
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        try {
            switch (path) {
                case "/api/v1/inspect/item" -> handleInspectItem(exchange);
                case "/api/v1/inspect/item/diff" -> handleDiffItem(exchange);
                case "/api/v1/inspect/registry" -> handleRegistry(exchange);
                case "/api/v1/inspect/tag" -> handleTag(exchange);
                default -> sendResponse(exchange, 404, "{\"error\":\"Unknown inspection endpoint\"}");
            }
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"error\":\"Internal server error: " + escapeJson(e.getMessage()) + "\"}");
        }
    }

    private void handleInspectItem(HttpExchange exchange) throws IOException {
        Map<String, String> params = "GET".equalsIgnoreCase(exchange.getRequestMethod())
            ? parseQueryParams(exchange)
            : parseJsonMap(readRequestBody(exchange));

        String targetSlot = params.getOrDefault("target_slot", params.getOrDefault("targetSlot", "MAIN_HAND"));
        Integer containerSlot = params.containsKey("container_slot") ? Integer.valueOf(params.get("container_slot")) : (params.containsKey("containerSlot") ? Integer.valueOf(params.get("containerSlot")) : null);
        Integer cx = params.containsKey("container_x") ? Integer.valueOf(params.get("container_x")) : (params.containsKey("containerX") ? Integer.valueOf(params.get("containerX")) : null);
        Integer cy = params.containsKey("container_y") ? Integer.valueOf(params.get("container_y")) : (params.containsKey("containerY") ? Integer.valueOf(params.get("containerY")) : null);
        Integer cz = params.containsKey("container_z") ? Integer.valueOf(params.get("container_z")) : (params.containsKey("containerZ") ? Integer.valueOf(params.get("containerZ")) : null);

        ItemStackInspectionSummary res = adapter.inspectItemStack(
            new InspectionPayloads.ItemInspectRequest(targetSlot, containerSlot, cx, cy, cz)
        );

        sendResponse(exchange, 200, serializeItemSummary(res));
    }

    private void handleDiffItem(HttpExchange exchange) throws IOException {
        Map<String, String> body = parseJsonMap(readRequestBody(exchange));
        String baseSlot = body.getOrDefault("baseSlot", "MAIN_HAND");
        String targetSlot = body.getOrDefault("targetSlot", "OFF_HAND");

        ItemStackDiffSummary res = adapter.diffItemStacks(
            new InspectionPayloads.ItemDiffRequest(baseSlot, targetSlot, null, null)
        );

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"identical\":").append(res.identical()).append(",");
        sb.append("\"count_delta\":").append(res.countDelta()).append(",");
        sb.append("\"damage_delta\":").append(res.damageDelta()).append(",");
        sb.append("\"components_added\":[");
        for (int i = 0; i < res.componentsAdded().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(res.componentsAdded().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"components_removed\":[");
        for (int i = 0; i < res.componentsRemoved().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(res.componentsRemoved().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"components_modified\":[");
        for (int i = 0; i < res.componentsModified().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(res.componentsModified().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");

        sendResponse(exchange, 200, sb.toString());
    }

    private void handleRegistry(HttpExchange exchange) throws IOException {
        Map<String, String> params = "GET".equalsIgnoreCase(exchange.getRequestMethod())
            ? parseQueryParams(exchange)
            : parseJsonMap(readRequestBody(exchange));

        String regId = params.getOrDefault("registryId", "minecraft:item");
        String ns = params.get("namespaceFilter");
        String search = params.get("searchFilter");
        Integer offset = params.containsKey("offset") ? Integer.parseInt(params.get("offset")) : 0;
        Integer limit = params.containsKey("limit") ? Integer.parseInt(params.get("limit")) : 50;

        RegistryInspectionResponse res = adapter.queryRegistry(
            new InspectionPayloads.RegistryQueryRequest(regId, ns, search, offset, limit)
        );

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"registry_id\":\"").append(escapeJson(res.registryId())).append("\",");
        sb.append("\"total_count\":").append(res.totalCount()).append(",");
        sb.append("\"offset\":").append(res.offset()).append(",");
        sb.append("\"limit\":").append(res.limit()).append(",");
        sb.append("\"has_more\":").append(res.hasMore()).append(",");
        sb.append("\"entries\":[");
        for (int i = 0; i < res.entries().size(); i++) {
            if (i > 0) sb.append(",");
            RegistryEntrySummary e = res.entries().get(i);
            sb.append("{")
                .append("\"id\":\"").append(escapeJson(e.entryId())).append("\",")
                .append("\"namespace\":\"").append(escapeJson(e.namespace())).append("\",")
                .append("\"is_default\":").append(e.isDefault()).append(",")
                .append("\"tags\":[");
            for (int ti = 0; ti < e.tags().size(); ti++) {
                if (ti > 0) sb.append(",");
                sb.append("\"").append(escapeJson(e.tags().get(ti))).append("\"");
            }
            sb.append("]}");
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");

        sendResponse(exchange, 200, sb.toString());
    }

    private void handleTag(HttpExchange exchange) throws IOException {
        Map<String, String> params = "GET".equalsIgnoreCase(exchange.getRequestMethod())
            ? parseQueryParams(exchange)
            : parseJsonMap(readRequestBody(exchange));

        String regId = params.getOrDefault("registryId", "minecraft:item");
        String tagId = params.getOrDefault("tagId", "minecraft:swords");

        TagInspectionResponse res = adapter.queryTag(
            new InspectionPayloads.TagQueryRequest(regId, tagId)
        );

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"registry_id\":\"").append(escapeJson(res.registryId())).append("\",");
        sb.append("\"tag_id\":\"").append(escapeJson(res.tagId())).append("\",");
        sb.append("\"total_entries\":").append(res.totalEntries()).append(",");
        sb.append("\"entries\":[");
        for (int i = 0; i < res.entries().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(res.entries().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");

        sendResponse(exchange, 200, sb.toString());
    }

    private String serializeItemSummary(ItemStackInspectionSummary res) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"item_id\":\"").append(escapeJson(res.itemId())).append("\",");
        sb.append("\"count\":").append(res.count()).append(",");
        sb.append("\"max_count\":").append(res.maxCount()).append(",");
        sb.append("\"damage\":").append(res.damage() != null ? res.damage() : "null").append(",");
        sb.append("\"max_damage\":").append(res.maxDamage() != null ? res.maxDamage() : "null").append(",");
        sb.append("\"custom_name\":").append(res.customName() != null ? "\"" + escapeJson(res.customName()) + "\"" : "null").append(",");
        sb.append("\"unbreakable\":").append(res.unbreakable()).append(",");
        sb.append("\"rarity\":\"").append(escapeJson(res.rarity())).append("\",");
        sb.append("\"is_food\":").append(res.isFood()).append(",");
        sb.append("\"lore\":[");
        for (int i = 0; i < res.lore().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(res.lore().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"components\":[");
        for (int i = 0; i < res.components().size(); i++) {
            if (i > 0) sb.append(",");
            DataComponentSummary c = res.components().get(i);
            sb.append("{")
                .append("\"type\":\"").append(escapeJson(c.componentType())).append("\",")
                .append("\"value\":\"").append(escapeJson(c.valueString())).append("\"")
                .append("}");
        }
        sb.append("],");
        sb.append("\"enchantments\":{");
        int ei = 0;
        for (var entry : res.enchantments().entrySet()) {
            if (ei++ > 0) sb.append(",");
            sb.append("\"").append(escapeJson(entry.getKey())).append("\":").append(entry.getValue());
        }
        sb.append("},");
        sb.append("\"metadata\":").append(res.metadata().toJson());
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
