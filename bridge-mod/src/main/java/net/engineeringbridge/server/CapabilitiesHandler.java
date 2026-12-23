package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.capabilities.Capability;
import net.engineeringbridge.capabilities.CapabilityRegistry;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

public class CapabilitiesHandler implements HttpHandler {
    private final CapabilityRegistry registry;

    public CapabilitiesHandler() {
        this(CapabilityRegistry.getInstance());
    }

    public CapabilitiesHandler(CapabilityRegistry registry) {
        this.registry = registry;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, -1);
            return;
        }

        List<Capability> all = registry.getAll();
        StringBuilder sb = new StringBuilder();
        sb.append("{\"status\":\"OK\",\"total\":").append(all.size()).append(",\"capabilities\":[");

        for (int i = 0; i < all.size(); i++) {
            if (i > 0) sb.append(",");
            Capability c = all.get(i);
            sb.append("{")
              .append("\"id\":\"").append(escape(c.id())).append("\",")
              .append("\"name\":\"").append(escape(c.name())).append("\",")
              .append("\"category\":\"").append(escape(c.category())).append("\",")
              .append("\"description\":\"").append(escape(c.description())).append("\",")
              .append("\"security_level\":\"").append(escape(c.securityLevel())).append("\",")
              .append("\"minecraft_version\":\"").append(escape(c.minecraftVersion())).append("\",")
              .append("\"status\":\"").append(escape(c.status())).append("\",")
              .append("\"parameters\":[");

            for (int p = 0; p < c.parameters().size(); p++) {
                if (p > 0) sb.append(",");
                sb.append("\"").append(escape(c.parameters().get(p))).append("\"");
            }
            sb.append("]}");
        }
        sb.append("]}");

        byte[] bytes = sb.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\b", "\\b")
                .replace("\f", "\\f")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
