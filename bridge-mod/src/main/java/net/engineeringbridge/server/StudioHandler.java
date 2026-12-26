package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.studio.ImageDiffAnalyzer;
import net.engineeringbridge.studio.StudioPayloads;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-JDK HTTP handler for Bridge 5.1 Live Creative Studio endpoints (/api/v1/studio/*).
 */
public class StudioHandler implements HttpHandler {
    private final MinecraftAdapter adapter;

    public StudioHandler(MinecraftAdapter adapter) {
        this.adapter = adapter != null ? adapter : MinecraftAdapterFactory.getAdapter();
    }

    public StudioHandler() {
        this(MinecraftAdapterFactory.getAdapter());
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod();
        try {
            switch (path) {
                case "/api/v1/studio/shader/status" -> {
                    if (!"GET".equalsIgnoreCase(method)) sendMethodNotAllowed(exchange);
                    else handleShaderStatus(exchange);
                }
                case "/api/v1/studio/shader/reload" -> {
                    if (!"POST".equalsIgnoreCase(method)) sendMethodNotAllowed(exchange);
                    else handleShaderReload(exchange);
                }
                case "/api/v1/studio/image/diff" -> {
                    if (!"POST".equalsIgnoreCase(method)) sendMethodNotAllowed(exchange);
                    else handleImageDiff(exchange);
                }
                case "/api/v1/studio/packs" -> {
                    if (!"GET".equalsIgnoreCase(method)) sendMethodNotAllowed(exchange);
                    else handlePacksList(exchange);
                }
                case "/api/v1/studio/resourcepack/apply" -> {
                    if (!"POST".equalsIgnoreCase(method)) sendMethodNotAllowed(exchange);
                    else handleResourcePackApply(exchange);
                }
                case "/api/v1/studio/datapack/reload" -> {
                    if (!"POST".equalsIgnoreCase(method)) sendMethodNotAllowed(exchange);
                    else handleDataPackReload(exchange);
                }
                default -> sendResponse(exchange, 404, "{\"status\":\"FAILED\",\"error\":\"Unknown studio endpoint\"}");
            }
        } catch (IllegalArgumentException e) {
            sendResponse(exchange, 400, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + SimpleJsonParser.escape(e.getMessage()) + "\"}");
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"Studio internal error: " + SimpleJsonParser.escape(e.getMessage()) + "\"}");
        }
    }

    private void handleShaderStatus(HttpExchange exchange) throws IOException {
        StudioPayloads.ShaderStatusSummary s = adapter.getStudioShaderStatus();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("adapter_type", adapter.isLive() ? "LIVE" : "MOCK");
        out.put("iris_installed", s.irisInstalled());
        out.put("shaders_enabled", s.shadersEnabled());
        out.put("current_pack", s.currentPack());
        out.put("pipeline_class", s.pipelineClass());
        out.put("using_iris_pipeline", s.usingIrisPipeline());
        out.put("incompatible_pack", s.incompatiblePack());
        out.put("profile_info", s.profileInfo());
        out.put("options", s.options() != null ? s.options() : Map.of());
        out.put("available_packs", s.availablePacks() != null ? s.availablePacks() : List.of());
        out.put("stored_error", s.storedError());
        out.put("parsed_errors", serializeShaderErrors(s.parsedErrors()));
        sendResponse(exchange, 200, SimpleJsonParser.toJson(out));
    }

    private void handleShaderReload(HttpExchange exchange) throws IOException {
        Map<String, Object> json = SimpleJsonParser.parseObject(readBody(exchange));
        if (!SimpleJsonParser.getBoolean(json, "allow_mutations", false)) {
            sendResponse(exchange, 403, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"Mutation rejected: allow_mutations=true required.\"}");
            return;
        }
        String packName = SimpleJsonParser.getString(json, "pack_name");
        Boolean enabled = json.containsKey("enabled") && json.get("enabled") != null
            ? SimpleJsonParser.getBoolean(json, "enabled", true)
            : null;
        Map<String, String> options = SimpleJsonParser.getStringMap(json, "options");
        boolean resetOptions = SimpleJsonParser.getBoolean(json, "reset_options", false);

        StudioPayloads.ShaderReloadResult res = adapter.reloadStudioShader(packName, enabled, options, resetOptions);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", res.success() ? "OK" : "FAILED");
        out.put("success", res.success());
        out.put("pack_name", res.packName());
        out.put("compile_ms", res.compileMs());
        out.put("pipeline_class", res.pipelineClass());
        out.put("using_iris_pipeline", res.usingIrisPipeline());
        out.put("fallback_to_vanilla", res.fallbackToVanilla());
        out.put("stored_error", res.storedError());
        out.put("parsed_errors", serializeShaderErrors(res.parsedErrors()));
        out.put("new_log_errors", res.newLogErrors() != null ? res.newLogErrors() : List.of());
        out.put("applied_options", res.appliedOptions() != null ? res.appliedOptions() : Map.of());
        out.put("error", res.error());
        sendResponse(exchange, 200, SimpleJsonParser.toJson(out));
    }

    private void handleImageDiff(HttpExchange exchange) throws IOException {
        Map<String, Object> json = SimpleJsonParser.parseObject(readBody(exchange));
        String beforePath = SimpleJsonParser.getString(json, "before_path");
        String afterPath = SimpleJsonParser.getString(json, "after_path");
        boolean writeDiff = SimpleJsonParser.getBoolean(json, "write_diff_image", true);
        String diffOutput = SimpleJsonParser.getString(json, "diff_output_path");
        int threshold = SimpleJsonParser.getInt(json, "pixel_threshold", 8);

        StudioPayloads.ImageDiffResult res = ImageDiffAnalyzer.compare(beforePath, afterPath, writeDiff, diffOutput, threshold);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", res.success() ? "OK" : "FAILED");
        out.put("success", res.success());
        out.put("width", res.width());
        out.put("height", res.height());
        out.put("mse", res.mse());
        out.put("psnr_db", res.psnrDb());
        out.put("mean_abs_diff", res.meanAbsDiff());
        out.put("changed_pixels_percent", res.changedPixelsPercent());
        out.put("before_mean_luma", res.beforeMeanLuma());
        out.put("after_mean_luma", res.afterMeanLuma());
        out.put("before_clipped_high_percent", res.beforeClippedHighPercent());
        out.put("after_clipped_high_percent", res.afterClippedHighPercent());
        out.put("before_clipped_low_percent", res.beforeClippedLowPercent());
        out.put("after_clipped_low_percent", res.afterClippedLowPercent());
        out.put("diff_image_path", res.diffImagePath());
        out.put("error", res.error());
        sendResponse(exchange, res.success() ? 200 : 400, SimpleJsonParser.toJson(out));
    }

    private void handlePacksList(HttpExchange exchange) throws IOException {
        StudioPayloads.PacksListSummary summary = adapter.listStudioPacks();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", "OK");
        out.put("adapter_type", adapter.isLive() ? "LIVE" : "MOCK");
        out.put("resource_packs", serializePackEntries(summary.resourcePacks()));
        out.put("data_packs", serializePackEntries(summary.dataPacks()));
        out.put("resource_pack_dir", summary.resourcePackDir());
        out.put("data_pack_dir", summary.dataPackDir());
        sendResponse(exchange, 200, SimpleJsonParser.toJson(out));
    }

    private void handleResourcePackApply(HttpExchange exchange) throws IOException {
        Map<String, Object> json = SimpleJsonParser.parseObject(readBody(exchange));
        if (!SimpleJsonParser.getBoolean(json, "allow_mutations", false)) {
            sendResponse(exchange, 403, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"Mutation rejected: allow_mutations=true required.\"}");
            return;
        }
        List<String> enable = SimpleJsonParser.getStringList(json, "enable");
        List<String> disable = SimpleJsonParser.getStringList(json, "disable");
        boolean reload = SimpleJsonParser.getBoolean(json, "reload", true);

        StudioPayloads.PackReloadResult res = adapter.applyStudioResourcePacks(enable, disable, reload);
        sendPackReload(exchange, res);
    }

    private void handleDataPackReload(HttpExchange exchange) throws IOException {
        Map<String, Object> json = SimpleJsonParser.parseObject(readBody(exchange));
        if (!SimpleJsonParser.getBoolean(json, "allow_mutations", false)) {
            sendResponse(exchange, 403, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"Mutation rejected: allow_mutations=true required.\"}");
            return;
        }
        List<String> enable = SimpleJsonParser.getStringList(json, "enable");
        List<String> disable = SimpleJsonParser.getStringList(json, "disable");

        StudioPayloads.PackReloadResult res = adapter.reloadStudioDataPacks(enable, disable);
        sendPackReload(exchange, res);
    }

    private void sendPackReload(HttpExchange exchange, StudioPayloads.PackReloadResult res) throws IOException {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", res.success() ? "OK" : "FAILED");
        out.put("success", res.success());
        out.put("kind", res.kind());
        out.put("reload_ms", res.reloadMs());
        out.put("enabled_packs", res.enabledPacks() != null ? res.enabledPacks() : List.of());
        out.put("new_errors", res.newErrors() != null ? res.newErrors() : List.of());
        out.put("missing_textures", res.missingTextures() != null ? res.missingTextures() : List.of());
        out.put("error", res.error());
        sendResponse(exchange, 200, SimpleJsonParser.toJson(out));
    }

    private static List<Map<String, Object>> serializeShaderErrors(List<StudioPayloads.ShaderErrorDetail> errs) {
        if (errs == null || errs.isEmpty()) return List.of();
        List<Map<String, Object>> list = new ArrayList<>(errs.size());
        for (var e : errs) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("file", e.file());
            m.put("line", e.line());
            m.put("stage", e.stage());
            m.put("message", e.message());
            list.add(m);
        }
        return list;
    }

    private static List<Map<String, Object>> serializePackEntries(List<StudioPayloads.PackEntry> entries) {
        if (entries == null || entries.isEmpty()) return List.of();
        List<Map<String, Object>> list = new ArrayList<>(entries.size());
        for (var p : entries) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", p.id());
            m.put("display_name", p.displayName());
            m.put("enabled", p.enabled());
            m.put("required", p.required());
            m.put("kind", p.kind());
            list.add(m);
        }
        return list;
    }

    private String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void sendMethodNotAllowed(HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(405, -1);
    }

    private void sendResponse(HttpExchange exchange, int code, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.getResponseHeaders().set("X-Bridge-Adapter", adapter.isLive() ? "LIVE" : "MOCK");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }
}
