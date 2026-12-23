package net.engineeringbridge.server;

import com.sun.net.httpserver.Filter;
import com.sun.net.httpserver.HttpExchange;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;

public class SecurityFilter extends Filter {
    private static final long MAX_BODY_BYTES = 65536; // 64 KB max payload limit
    private final String expectedToken;

    public SecurityFilter(String expectedToken) {
        this.expectedToken = expectedToken;
    }

    @Override
    public void doFilter(HttpExchange exchange, Chain chain) throws IOException {
        InetAddress remote = exchange.getRemoteAddress().getAddress();
        if (!remote.isLoopbackAddress()) {
            sendError(exchange, 403, "Forbidden: Non-loopback access is strictly prohibited.");
            return;
        }

        // Enforce maximum payload size via Content-Length header if present
        String contentLengthHeader = exchange.getRequestHeaders().getFirst("Content-Length");
        if (contentLengthHeader != null) {
            try {
                long length = Long.parseLong(contentLengthHeader);
                if (length > MAX_BODY_BYTES) {
                    sendError(exchange, 413, "Payload Too Large: Maximum allowed request size is 64KB.");
                    return;
                }
            } catch (NumberFormatException ignored) {}
        }

        String path = exchange.getRequestURI().getPath();
        if ("/api/v1/health".equals(path)) {
            chain.doFilter(exchange);
            return;
        }

        String tokenHeader = exchange.getRequestHeaders().getFirst("X-Bridge-Token");
        if (expectedToken != null && !expectedToken.isEmpty()) {
            if (tokenHeader == null || tokenHeader.isBlank() || !tokenHeader.equals(expectedToken)) {
                sendError(exchange, 401, "Unauthorized: Invalid or missing X-Bridge-Token header.");
                return;
            }
        }

        chain.doFilter(exchange);
    }

    @Override
    public String description() {
        return "Loopback, Token and Payload-Size Security Filter";
    }

    private void sendError(HttpExchange exchange, int statusCode, String message) throws IOException {
        String json = "{\"error\": \"" + message.replace("\"", "\\\"") + "\", \"status\": " + statusCode + "}";
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
