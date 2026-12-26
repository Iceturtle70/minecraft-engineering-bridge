package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.diagnostics.BridgeEventRecord;
import net.engineeringbridge.diagnostics.DiagnosticsPayloads;
import net.engineeringbridge.diagnostics.PacketTraceRecord;
import net.engineeringbridge.diagnostics.TickTelemetryRecord;
import net.engineeringbridge.tracer.ModInteractionReport;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class DiagnosticsHandler implements HttpHandler {
    private final MinecraftAdapter adapter;

    public DiagnosticsHandler(MinecraftAdapter adapter) {
        this.adapter = adapter != null ? adapter : MinecraftAdapterFactory.getAdapter();
    }

    public DiagnosticsHandler() {
        this(MinecraftAdapterFactory.getAdapter());
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        try {
            switch (path) {
                case "/api/v1/diagnostics/events" -> handleEvents(exchange);
                case "/api/v1/diagnostics/packets" -> handlePackets(exchange);
                case "/api/v1/diagnostics/packets/config" -> handlePacketConfig(exchange);
                case "/api/v1/diagnostics/ticks" -> handleTicks(exchange);
                case "/api/v1/diagnostics/tracer/begin" -> handleTracerBegin(exchange);
                case "/api/v1/diagnostics/tracer/end" -> handleTracerEnd(exchange);
                case "/api/v1/diagnostics/mixins" -> handleMixins(exchange);
                case "/api/v1/diagnostics/errors" -> handleErrors(exchange);
                default -> sendResponse(exchange, 404, "{\"error\":\"Unknown diagnostics endpoint\"}");
            }
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"error\":\"Internal server error: " + escapeJson(e.getMessage()) + "\"}");
        }
    }

    private void handleEvents(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQueryParams(exchange);
        String type = q.get("type");
        String corr = q.containsKey("correlation_id") ? q.get("correlation_id") : q.get("correlationId");
        Long since = q.containsKey("since_tick") ? Long.valueOf(q.get("since_tick")) : (q.containsKey("sinceTick") ? Long.valueOf(q.get("sinceTick")) : null);
        Integer limit = q.containsKey("limit") ? Integer.valueOf(q.get("limit")) : 100;

        var res = adapter.queryEvents(new DiagnosticsPayloads.EventsQueryRequest(type, corr, since, limit));
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"count\":").append(res.count()).append(",");
        sb.append("\"events\":[");
        for (int i = 0; i < res.events().size(); i++) {
            if (i > 0) sb.append(",");
            serializeEvent(sb, res.events().get(i));
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");
        sendResponse(exchange, 200, sb.toString());
    }

    private void handlePackets(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQueryParams(exchange);
        String dir = q.get("direction");
        String type = q.get("type");
        Integer limit = q.containsKey("limit") ? Integer.parseInt(q.get("limit")) : 100;

        var res = adapter.queryPackets(dir, type, limit);
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"enabled\":").append(res.enabled()).append(",");
        sb.append("\"count\":").append(res.count()).append(",");
        sb.append("\"packets\":[");
        for (int i = 0; i < res.packets().size(); i++) {
            if (i > 0) sb.append(",");
            PacketTraceRecord p = res.packets().get(i);
            sb.append("{")
                .append("\"trace_id\":").append(p.traceId()).append(",")
                .append("\"timestamp\":").append(p.timestamp()).append(",")
                .append("\"tick\":").append(p.tick()).append(",")
                .append("\"direction\":\"").append(escapeJson(p.direction())).append("\",")
                .append("\"packet_type\":\"").append(escapeJson(p.packetType())).append("\",")
                .append("\"size_bytes\":").append(p.sizeBytes()).append(",")
                .append("\"payload_summary\":\"").append(escapeJson(p.payloadSummary())).append("\",")
                .append("\"channel\":\"").append(escapeJson(p.channel())).append("\",")
                .append("\"correlation_id\":\"").append(escapeJson(p.correlationId())).append("\"")
                .append("}");
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");
        sendResponse(exchange, 200, sb.toString());
    }

    private void handlePacketConfig(HttpExchange exchange) throws IOException {
        Map<String, String> body = parseJsonMap(readRequestBody(exchange));
        boolean enabled = Boolean.parseBoolean(body.getOrDefault("enabled", "true"));
        var res = adapter.setPacketTracingEnabled(enabled);
        sendResponse(exchange, 200, "{\"enabled\":" + res.enabled() + ",\"metadata\":" + res.metadata().toJson() + "}");
    }

    private void handleTicks(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQueryParams(exchange);
        Integer samples = q.containsKey("samples") ? Integer.parseInt(q.get("samples")) : 60;
        var res = adapter.getTickDiagnostics(samples);

        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"stats\":{")
            .append("\"mean_server_mspt\":").append(res.stats().meanServerMspt()).append(",")
            .append("\"min_server_mspt\":").append(res.stats().minServerMspt()).append(",")
            .append("\"max_server_mspt\":").append(res.stats().maxServerMspt()).append(",")
            .append("\"p95_server_mspt\":").append(res.stats().p95ServerMspt()).append(",")
            .append("\"estimated_tps\":").append(res.stats().estimatedTps()).append(",")
            .append("\"mean_client_duration_ms\":").append(res.stats().meanClientDurationMs()).append(",")
            .append("\"sample_count\":").append(res.stats().sampleCount())
            .append("},");
        sb.append("\"history\":[");
        for (int i = 0; i < res.history().size(); i++) {
            if (i > 0) sb.append(",");
            TickTelemetryRecord r = res.history().get(i);
            sb.append("{")
                .append("\"timestamp\":").append(r.timestamp()).append(",")
                .append("\"client_tick\":").append(r.clientTick()).append(",")
                .append("\"server_tick\":").append(r.serverTick()).append(",")
                .append("\"client_tick_duration_ms\":").append(r.clientTickDurationMs()).append(",")
                .append("\"server_tick_mspt\":").append(r.serverTickMspt()).append(",")
                .append("\"instantaneous_tps\":").append(r.instantaneousTps()).append(",")
                .append("\"active_entities\":").append(r.activeEntities()).append(",")
                .append("\"active_block_entities\":").append(r.activeBlockEntities()).append(",")
                .append("\"scheduled_ticks\":").append(r.scheduledTicks())
                .append("}");
        }
        sb.append("],");
        sb.append("\"metadata\":").append(res.metadata().toJson());
        sb.append("}");
        sendResponse(exchange, 200, sb.toString());
    }

    private void handleTracerBegin(HttpExchange exchange) throws IOException {
        Map<String, String> body = parseJsonMap(readRequestBody(exchange));
        String traceId = body.getOrDefault("traceId", "trace_" + System.currentTimeMillis());
        String action = body.getOrDefault("actionName", "ACTION");
        String held = body.get("heldItem");
        String target = body.get("targetBlock");
        var res = adapter.beginModTrace(traceId, action, held, target);
        sendResponse(exchange, 200, serializeTraceReport(res));
    }

    private void handleTracerEnd(HttpExchange exchange) throws IOException {
        Map<String, String> body = parseJsonMap(readRequestBody(exchange));
        String traceId = body.getOrDefault("traceId", "trace_0");
        var res = adapter.endModTrace(traceId, List.of(), List.of());
        sendResponse(exchange, 200, serializeTraceReport(res));
    }

    private void handleMixins(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQueryParams(exchange);
        String target = q.containsKey("target")
            ? java.net.URLDecoder.decode(q.get("target"), StandardCharsets.UTF_8)
            : (q.containsKey("target_class") ? java.net.URLDecoder.decode(q.get("target_class"), StandardCharsets.UTF_8) : "HandledScreen");
        String modId = q.containsKey("mod_id")
            ? java.net.URLDecoder.decode(q.get("mod_id"), StandardCharsets.UTF_8)
            : null;
        var res = adapter.inspectMixins(target, modId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("target_class", res.targetClass());
        out.put("resolved_internal_name", res.resolvedInternalName());
        out.put("count", res.count());
        if (res.error() != null) {
            out.put("error", res.error());
        }
        List<Map<String, Object>> mixinList = new ArrayList<>(res.mixins().size());
        for (var m : res.mixins()) {
            Map<String, Object> mm = new LinkedHashMap<>();
            mm.put("mixin_class", m.mixinClass());
            mm.put("mixin_name", m.mixinName());
            mm.put("config_name", m.configName());
            mm.put("owner_mod_id", m.ownerModId());
            mm.put("priority", m.priority());
            mm.put("phase", m.phase());
            mm.put("targets", m.targets());
            mixinList.add(mm);
        }
        out.put("mixins", mixinList);
        sendResponse(exchange, 200, SimpleJsonParser.toJson(out));
    }

    private void handleErrors(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQueryParams(exchange);
        long sinceId = q.containsKey("since_id") ? Long.parseLong(q.get("since_id")) : 0L;
        int limit = q.containsKey("limit") ? Integer.parseInt(q.get("limit")) : 50;
        var errors = adapter.queryLiveErrors(sinceId, limit);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", errors.size());
        long latestId = errors.isEmpty() ? sinceId : errors.get(errors.size() - 1).id();
        out.put("latest_id", latestId);
        List<Map<String, Object>> list = new ArrayList<>(errors.size());
        for (var e : errors) {
            Map<String, Object> em = new LinkedHashMap<>();
            em.put("id", e.id());
            em.put("timestamp_ms", e.timestampMs());
            em.put("level", e.level());
            em.put("logger", e.logger());
            em.put("exception_class", e.exceptionClass());
            em.put("message", e.message());
            em.put("top_frames", e.topFrames());
            em.put("count", e.count());
            list.add(em);
        }
        out.put("errors", list);
        sendResponse(exchange, 200, SimpleJsonParser.toJson(out));
    }

    private String serializeTraceReport(ModInteractionReport r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"trace_id\":\"").append(escapeJson(r.traceId())).append("\",");
        sb.append("\"action_name\":\"").append(escapeJson(r.actionName())).append("\",");
        sb.append("\"started_tick\":").append(r.startedTick()).append(",");
        sb.append("\"ended_tick\":").append(r.endedTick()).append(",");
        sb.append("\"duration_ms\":").append(r.durationMs()).append(",");
        sb.append("\"target_block\":").append(r.targetBlock() != null ? "\"" + escapeJson(r.targetBlock()) + "\"" : "null").append(",");
        sb.append("\"held_item\":").append(r.heldItem() != null ? "\"" + escapeJson(r.heldItem()) + "\"" : "null").append(",");
        sb.append("\"hypothesis\":\"").append(escapeJson(r.hypothesis())).append("\",");
        sb.append("\"verification_status\":\"").append(escapeJson(r.verificationStatus())).append("\",");
        sb.append("\"involved_mods\":[");
        for (int i = 0; i < r.involvedMods().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(r.involvedMods().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"metadata\":").append(r.metadata().toJson());
        sb.append("}");
        return sb.toString();
    }

    private void serializeEvent(StringBuilder sb, BridgeEventRecord e) {
        sb.append("{")
            .append("\"event_id\":").append(e.eventId()).append(",")
            .append("\"timestamp\":").append(e.timestamp()).append(",")
            .append("\"tick\":").append(e.tick()).append(",")
            .append("\"event_type\":\"").append(escapeJson(e.eventType())).append("\",")
            .append("\"affected_ids\":[");
        for (int i = 0; i < e.affectedIds().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escapeJson(e.affectedIds().get(i))).append("\"");
        }
        sb.append("],");
        sb.append("\"pos\":").append(e.pos() != null ? e.pos().toJson() : "null").append(",");
        sb.append("\"thread\":\"").append(escapeJson(e.threadName())).append("\",");
        sb.append("\"correlation_id\":").append(e.correlationId() != null ? "\"" + escapeJson(e.correlationId()) + "\"" : "null").append(",");
        sb.append("\"provenance\":\"").append(escapeJson(e.provenance())).append("\",");
        sb.append("\"verification_status\":\"").append(escapeJson(e.verificationStatus())).append("\"")
            .append("}");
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
