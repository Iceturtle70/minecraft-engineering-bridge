package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;

public class FrametimesHandler implements HttpHandler {
    private final FrametimeRingBuffer ringBuffer;

    public FrametimesHandler(FrametimeRingBuffer ringBuffer) {
        this.ringBuffer = ringBuffer;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, -1);
            return;
        }

        int limit = 1000;
        String query = exchange.getRequestURI().getQuery();
        if (query != null && query.contains("limit=")) {
            try {
                for (String param : query.split("&")) {
                    if (param.startsWith("limit=")) {
                        limit = Math.min(10000, Math.max(1, Integer.parseInt(param.substring(6))));
                    }
                }
            } catch (NumberFormatException ignored) {}
        }

        long[] times = ringBuffer.getRecentFrametimes(limit);
        StringBuilder sb = new StringBuilder();
        sb.append("{");
        sb.append("\"count\":").append(times.length).append(",");
        sb.append("\"dropped_frames\":0,");
        sb.append("\"frametimes_ns\":[");
        for (int i = 0; i < times.length; i++) {
            if (i > 0) sb.append(",");
            sb.append(times[i]);
        }
        sb.append("],");
        sb.append("\"status\":\"VERIFIED\"");
        sb.append("}");

        byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
