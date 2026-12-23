package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.profiler.DiagnosticsCollector;
import net.engineeringbridge.profiler.JfrController;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class ProfilerHandler implements HttpHandler {
    private final JfrController jfrController;

    public ProfilerHandler(JfrController jfrController) {
        this.jfrController = jfrController;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase();

        if ("/api/v1/profiler/jfr".equals(path)) {
            if ("GET".equals(method)) {
                handleJfrStatus(exchange);
            } else if ("POST".equals(method)) {
                handleJfrPost(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else if ("/api/v1/diagnostics/threads".equals(path)) {
            if ("GET".equals(method)) {
                handleThreadDump(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else if ("/api/v1/diagnostics/gc".equals(path)) {
            if ("GET".equals(method)) {
                handleGc(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else if ("/api/v1/diagnostics/spark".equals(path)) {
            if ("GET".equals(method)) {
                handleSpark(exchange);
            } else {
                exchange.sendResponseHeaders(405, -1);
            }
        } else {
            exchange.sendResponseHeaders(404, -1);
        }
    }

    private void handleJfrStatus(HttpExchange exchange) throws IOException {
        JfrController.JfrStatus status = jfrController.getStatus();
        String json = String.format(
            "{\"is_recording\":%b,\"recording_name\":%s,\"start_epoch_ms\":%d,\"elapsed_seconds\":%d,\"last_dump_path\":%s,\"status\":\"VERIFIED\"}",
            status.isRecording(),
            status.recordingName() == null ? "null" : "\"" + escape(status.recordingName()) + "\"",
            status.startEpochMs(),
            status.elapsedSeconds(),
            status.dumpPath() == null ? "null" : "\"" + escape(status.dumpPath()) + "\""
        );
        sendResponse(exchange, 200, json);
    }

    private void handleJfrPost(HttpExchange exchange) throws IOException {
        String body;
        try (InputStream is = exchange.getRequestBody()) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        String action = extractField(body, "action");
        String name = extractField(body, "name");
        String preset = extractField(body, "preset");

        try {
            if ("START".equalsIgnoreCase(action)) {
                Map<String, Object> res = jfrController.start(name, preset, 0);
                sendResponse(exchange, 200, toJson(res));
            } else if ("STOP".equalsIgnoreCase(action)) {
                Map<String, Object> res = jfrController.stop();
                sendResponse(exchange, 200, toJson(res));
            } else if ("STATUS".equalsIgnoreCase(action)) {
                handleJfrStatus(exchange);
            } else {
                sendResponse(exchange, 400, "{\"error\":\"Invalid action. Must be START, STOP, or STATUS.\"}");
            }
        } catch (IllegalStateException e) {
            sendResponse(exchange, 409, "{\"error\":\"" + escape(e.getMessage()) + "\"}");
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"error\":\"JFR error: " + escape(e.getMessage()) + "\"}");
        }
    }

    private void handleThreadDump(HttpExchange exchange) throws IOException {
        Map<String, Object> dump = DiagnosticsCollector.captureThreadDump();
        sendResponse(exchange, 200, toJson(dump));
    }

    private void handleGc(HttpExchange exchange) throws IOException {
        Map<String, Object> gc = DiagnosticsCollector.captureGcInfo();
        sendResponse(exchange, 200, toJson(gc));
    }

    private void handleSpark(HttpExchange exchange) throws IOException {
        Map<String, Object> spark = DiagnosticsCollector.captureSparkStats();
        sendResponse(exchange, 200, toJson(spark));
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

    private String toJson(Object obj) {
        if (obj == null) return "null";
        if (obj instanceof String s) return "\"" + escape(s) + "\"";
        if (obj instanceof Number || obj instanceof Boolean) return obj.toString();
        if (obj instanceof Map<?, ?> map) {
            StringBuilder sb = new StringBuilder("{");
            int i = 0;
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (i > 0) sb.append(",");
                sb.append("\"").append(escape(e.getKey().toString())).append("\":").append(toJson(e.getValue()));
                i++;
            }
            sb.append("}");
            return sb.toString();
        }
        if (obj instanceof Iterable<?> iter) {
            StringBuilder sb = new StringBuilder("[");
            int i = 0;
            for (Object o : iter) {
                if (i > 0) sb.append(",");
                sb.append(toJson(o));
                i++;
            }
            sb.append("]");
            return sb.toString();
        }
        return "\"" + escape(obj.toString()) + "\"";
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
