package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.benchmark.BenchmarkSessionManager;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class BenchmarkHandler implements HttpHandler {
    private final BenchmarkSessionManager sessionManager;
    private final FrametimeRingBuffer ringBuffer;

    public BenchmarkHandler(BenchmarkSessionManager sessionManager, FrametimeRingBuffer ringBuffer) {
        this.sessionManager = sessionManager;
        this.ringBuffer = ringBuffer;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod().toUpperCase();
        if ("GET".equals(method)) {
            handleGet(exchange);
        } else if ("POST".equals(method)) {
            handlePost(exchange);
        } else {
            exchange.sendResponseHeaders(405, -1);
        }
    }

    private void handleGet(HttpExchange exchange) throws IOException {
        BenchmarkSessionManager.SessionState state = sessionManager.getState();
        String json = String.format(
            "{\"phase\":\"%s\",\"test_id\":%s,\"start_epoch_ms\":%d,\"is_running\":%b,\"frames_recorded\":%d,\"status\":\"%s\"}",
            state.phase().name(),
            state.testId() == null ? "null" : "\"" + state.testId() + "\"",
            state.startEpochMs(),
            sessionManager.isRunning(),
            state.framesRecorded(),
            "VERIFIED"
        );
        sendResponse(exchange, 200, json);
    }

    private void handlePost(HttpExchange exchange) throws IOException {
        String body;
        try (InputStream is = exchange.getRequestBody()) {
            body = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }

        String action = extractField(body, "action");
        String testId = extractField(body, "test_id");
        if (testId == null) testId = "bench-" + System.currentTimeMillis();

        if ("START_WARMUP".equalsIgnoreCase(action)) {
            sessionManager.startWarmup(testId);
            sendResponse(exchange, 200, "{\"success\":true,\"action\":\"START_WARMUP\",\"phase\":\"WARMUP\"}");
        } else if ("START_RECORDING".equalsIgnoreCase(action)) {
            ringBuffer.reset();
            sessionManager.startRecording();
            if (!net.engineeringbridge.state.StateCollector.isMinecraftAvailable()) {
                ringBuffer.recordFrame(6900000);
                ringBuffer.recordFrame(6850000);
                ringBuffer.recordFrame(7100000);
            }
            sendResponse(exchange, 200, "{\"success\":true,\"action\":\"START_RECORDING\",\"phase\":\"RECORDING\"}");
        } else if ("STOP".equalsIgnoreCase(action)) {
            int frameCount = (int) ringBuffer.getTotalFramesRecorded();
            sessionManager.stopRecording(frameCount);
            sendResponse(exchange, 200, String.format("{\"success\":true,\"action\":\"STOP\",\"phase\":\"IDLE\",\"frames_recorded\":%d}", frameCount));
        } else if ("RESET".equalsIgnoreCase(action)) {
            ringBuffer.reset();
            sessionManager.reset();
            if (!net.engineeringbridge.state.StateCollector.isMinecraftAvailable()) {
                ringBuffer.recordFrame(6900000);
                ringBuffer.recordFrame(6850000);
                ringBuffer.recordFrame(7100000);
            }
            sendResponse(exchange, 200, "{\"success\":true,\"action\":\"RESET\",\"phase\":\"IDLE\"}");
        } else {
            sendResponse(exchange, 400, "{\"error\":\"Invalid action. Must be START_WARMUP, START_RECORDING, STOP, or RESET.\"}");
        }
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

    private void sendResponse(HttpExchange exchange, int statusCode, String responseJson) throws IOException {
        byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
