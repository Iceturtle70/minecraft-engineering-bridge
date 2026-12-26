package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.gameplay.GameplayController;
import net.engineeringbridge.pipeline.PipelineEngine;
import net.engineeringbridge.world.perception.WorldPerceptionController;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * HTTP handler for atomic multi-step pipeline execution (/api/v1/pipeline/run).
 */
public class PipelineHandler implements HttpHandler {
    private final PipelineEngine engine;
    private final GameplayController gameplayController;

    public PipelineHandler(
        GameplayController gameplayController,
        WorldPerceptionController perceptionController,
        MinecraftAdapter adapter
    ) {
        this.gameplayController = gameplayController;
        this.engine = new PipelineEngine(gameplayController, perceptionController, adapter);
    }

    public PipelineHandler() {
        this(
            new GameplayController(),
            new WorldPerceptionController(),
            MinecraftAdapterFactory.getAdapter()
        );
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        if (!"/api/v1/pipeline/run".equals(exchange.getRequestURI().getPath())) {
            exchange.sendResponseHeaders(404, -1);
            return;
        }
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, -1);
            return;
        }
        try {
            String body = readBody(exchange);
            Map<String, Object> json = SimpleJsonParser.parseObject(body);
            boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
            boolean stopOnError = SimpleJsonParser.getBoolean(json, "stop_on_error", true);
            boolean autoRollback = SimpleJsonParser.getBoolean(json, "auto_rollback", false);
            boolean compact = SimpleJsonParser.getBoolean(json, "compact", true);
            List<Map<String, Object>> steps = SimpleJsonParser.getObjectList(json, "steps");
            Map<String, Object> checkpointBox = SimpleJsonParser.getObjectMap(json, "checkpoint_box");

            Map<String, Object> result = engine.run(
                steps, stopOnError, checkpointBox, autoRollback, compact, allowMutations
            );
            int code = Boolean.TRUE.equals(result.get("success")) || !steps.isEmpty() ? 200 : 400;
            sendResponse(exchange, code, SimpleJsonParser.toJson(result));
        } catch (SecurityException se) {
            sendResponse(exchange, 403, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + SimpleJsonParser.escape(se.getMessage()) + "\"}");
        } catch (IllegalArgumentException iae) {
            sendResponse(exchange, 400, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + SimpleJsonParser.escape(iae.getMessage()) + "\"}");
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + SimpleJsonParser.escape(e.getMessage()) + "\"}");
        }
    }

    private static String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void sendResponse(HttpExchange exchange, int code, String responseJson) throws IOException {
        byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.getResponseHeaders().set("X-Bridge-Adapter", gameplayController.getAdapterType());
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
