package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.state.StateCollector;

import java.io.IOException;
import java.io.OutputStream;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;

public class HealthHandler implements HttpHandler {
    private final String bridgeVersion;

    public HealthHandler(String bridgeVersion) {
        this.bridgeVersion = bridgeVersion;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, -1);
            return;
        }

        long uptime = ManagementFactory.getRuntimeMXBean().getUptime();
        String mcVer = StateCollector.getMinecraftVersion();

        String response = String.format(
            "{\"status\":\"UP\",\"bridge_version\":\"%s\",\"minecraft_version\":\"%s\",\"jvm_uptime_ms\":%d}",
            bridgeVersion, mcVer, uptime
        );

        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
