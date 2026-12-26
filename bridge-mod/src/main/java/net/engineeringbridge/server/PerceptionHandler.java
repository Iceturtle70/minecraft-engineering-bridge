package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.gameplay.GameplayController;
import net.engineeringbridge.gameplay.ItemStackSummary;
import net.engineeringbridge.gameplay.Position3D;
import net.engineeringbridge.gameplay.StatusEffectSummary;
import net.engineeringbridge.world.WorldCheckpointSummary;
import net.engineeringbridge.world.WorldRollbackResult;
import net.engineeringbridge.world.perception.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class PerceptionHandler implements HttpHandler {
    private final WorldPerceptionController controller;
    private final GameplayController gameplayController;

    public PerceptionHandler(WorldPerceptionController controller) {
        this.controller = controller;
        this.gameplayController = new GameplayController(controller.getAdapter());
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase();

        try {
            switch (path) {
                case "/api/v1/world/block/inspect":
                    handleBlockInspect(exchange);
                    break;
                case "/api/v1/world/region/scan":
                    handleRegionScan(exchange);
                    break;
                case "/api/v1/world/block/search":
                    handleBlockSearch(exchange);
                    break;
                case "/api/v1/world/block/watch":
                    handleBlockWatch(exchange);
                    break;
                case "/api/v1/world/container/inspect":
                    handleContainerInspect(exchange);
                    break;
                case "/api/v1/world/block-entity/inspect":
                    handleBlockEntityInspect(exchange);
                    break;
                case "/api/v1/world/entity/scan":
                    handleEntityScan(exchange);
                    break;
                case "/api/v1/world/entity/inspect":
                    handleEntityInspect(exchange);
                    break;
                case "/api/v1/world/entity/track":
                    handleEntityTrack(exchange);
                    break;
                case "/api/v1/world/spatial/query":
                    handleSpatialQuery(exchange);
                    break;
                case "/api/v1/world/raycast/query":
                    handleRaycastQuery(exchange);
                    break;
                case "/api/v1/player/perception":
                    handlePlayerPerception(exchange);
                    break;
                case "/api/v1/world/navigation/inspect":
                    handleNavigationInspect(exchange);
                    break;
                case "/api/v1/world/observation/snapshot":
                    handleObservationSnapshot(exchange);
                    break;
                case "/api/v1/world/observation/diff":
                    handleObservationDiff(exchange);
                    break;
                case "/api/v1/world/checkpoint":
                    handleCheckpointCreate(exchange);
                    break;
                case "/api/v1/world/rollback":
                    handleCheckpointRollback(exchange);
                    break;
                case "/api/v1/world/checkpoints":
                    handleCheckpointList(exchange);
                    break;
                default:
                    sendResponse(exchange, 404, "{\"status\":\"ERROR\",\"message\":\"Endpoint not found: " + path + "\"}");
            }
        } catch (SecurityException se) {
            sendResponse(exchange, 403, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + escape(se.getMessage()) + "\"}");
        } catch (Exception e) {
            e.printStackTrace();
            sendResponse(exchange, 500, "{\"status\":\"ERROR\",\"message\":\"" + escape(e.getMessage()) + "\"}");
        }
    }

    private void handleBlockInspect(HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
        int x = Integer.parseInt(query.getOrDefault("x", "0"));
        int y = Integer.parseInt(query.getOrDefault("y", "64"));
        int z = Integer.parseInt(query.getOrDefault("z", "0"));

        BlockInspectionSummary res = controller.inspectBlock(x, y, z);
        sendResponse(exchange, 200, serializeBlock(res));
    }

    private void handleRegionScan(HttpExchange exchange) throws IOException {
        PerceptionPayloads.RegionScanRequest req;
        if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            String body = readBody(exchange);
            Map<String, String> json = parseSimpleJson(body);
            int minX = json.containsKey("min_x") ? Integer.parseInt(json.get("min_x")) : (json.containsKey("minX") ? Integer.parseInt(json.get("minX")) : 0);
            int minY = json.containsKey("min_y") ? Integer.parseInt(json.get("min_y")) : (json.containsKey("minY") ? Integer.parseInt(json.get("minY")) : 64);
            int minZ = json.containsKey("min_z") ? Integer.parseInt(json.get("min_z")) : (json.containsKey("minZ") ? Integer.parseInt(json.get("minZ")) : 0);
            int maxX = json.containsKey("max_x") ? Integer.parseInt(json.get("max_x")) : (json.containsKey("maxX") ? Integer.parseInt(json.get("maxX")) : 0);
            int maxY = json.containsKey("max_y") ? Integer.parseInt(json.get("max_y")) : (json.containsKey("maxY") ? Integer.parseInt(json.get("maxY")) : 64);
            int maxZ = json.containsKey("max_z") ? Integer.parseInt(json.get("max_z")) : (json.containsKey("maxZ") ? Integer.parseInt(json.get("maxZ")) : 0);
            boolean includeAir = Boolean.parseBoolean(json.getOrDefault("include_air", json.getOrDefault("includeAir", "false")));
            int offset = json.containsKey("offset") ? Integer.parseInt(json.get("offset")) : 0;
            int limit = json.containsKey("limit") ? Integer.parseInt(json.get("limit")) : 1024;
            req = new PerceptionPayloads.RegionScanRequest(minX, minY, minZ, maxX, maxY, maxZ, includeAir, null, offset, limit);
        } else {
            Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
            int minX = Integer.parseInt(query.getOrDefault("min_x", "0"));
            int minY = Integer.parseInt(query.getOrDefault("min_y", "60"));
            int minZ = Integer.parseInt(query.getOrDefault("min_z", "0"));
            int maxX = Integer.parseInt(query.getOrDefault("max_x", "5"));
            int maxY = Integer.parseInt(query.getOrDefault("max_y", "65"));
            int maxZ = Integer.parseInt(query.getOrDefault("max_z", "5"));
            boolean includeAir = Boolean.parseBoolean(query.getOrDefault("include_air", "false"));
            int offset = Integer.parseInt(query.getOrDefault("offset", "0"));
            int limit = Integer.parseInt(query.getOrDefault("limit", "1024"));
            req = new PerceptionPayloads.RegionScanRequest(minX, minY, minZ, maxX, maxY, maxZ, includeAir, null, offset, limit);
        }

        PerceptionPayloads.RegionScanResponse res = controller.scanRegion(req);
        sendResponse(exchange, 200, serializeRegionScan(res));
    }

    private void handleBlockSearch(HttpExchange exchange) throws IOException {
        Map<String, String> params;
        if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            params = parseSimpleJson(readBody(exchange));
        } else {
            params = parseQuery(exchange.getRequestURI().getQuery());
        }

        int ox = Integer.parseInt(params.getOrDefault("origin_x", params.getOrDefault("originX", "0")));
        int oy = Integer.parseInt(params.getOrDefault("origin_y", params.getOrDefault("originY", "64")));
        int oz = Integer.parseInt(params.getOrDefault("origin_z", params.getOrDefault("originZ", "0")));
        int radius = Integer.parseInt(params.getOrDefault("radius", "16"));
        String blockId = params.getOrDefault("block_id", params.get("blockId"));
        int limit = Integer.parseInt(params.getOrDefault("limit", "64"));

        PerceptionPayloads.BlockSearchRequest req = new PerceptionPayloads.BlockSearchRequest(ox, oy, oz, radius, blockId, null, limit);
        PerceptionPayloads.BlockSearchResponse res = controller.searchBlocks(req);
        sendResponse(exchange, 200, serializeBlockSearch(res));
    }

    private void handleBlockWatch(HttpExchange exchange) throws IOException {
        Map<String, String> json = parseSimpleJson(readBody(exchange));
        int x = Integer.parseInt(json.getOrDefault("x", "0"));
        int y = Integer.parseInt(json.getOrDefault("y", "64"));
        int z = Integer.parseInt(json.getOrDefault("z", "0"));
        String action = json.getOrDefault("action", "CHECK");

        PerceptionPayloads.BlockWatchRequest req = new PerceptionPayloads.BlockWatchRequest(x, y, z, action);
        PerceptionPayloads.BlockWatchResponse res = controller.watchBlock(req);
        sendResponse(exchange, 200, serializeBlockWatch(res));
    }

    private void handleContainerInspect(HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
        int x = Integer.parseInt(query.getOrDefault("x", "0"));
        int y = Integer.parseInt(query.getOrDefault("y", "64"));
        int z = Integer.parseInt(query.getOrDefault("z", "0"));
        String side = query.get("side");
        boolean includeNbt = Boolean.parseBoolean(query.getOrDefault("include_nbt", "false"));
        boolean compact = Boolean.parseBoolean(query.getOrDefault("compact", "false"));
        boolean nonEmpty = Boolean.parseBoolean(query.getOrDefault("non_empty", compact ? "true" : "false"));

        ContainerInspectionSummary res = controller.inspectContainer(x, y, z, side, includeNbt);
        sendResponse(exchange, 200, serializeContainer(res, nonEmpty, compact));
    }

    private void handleBlockEntityInspect(HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
        int x = Integer.parseInt(query.getOrDefault("x", "0"));
        int y = Integer.parseInt(query.getOrDefault("y", "64"));
        int z = Integer.parseInt(query.getOrDefault("z", "0"));
        String side = query.get("side");
        boolean compact = Boolean.parseBoolean(query.getOrDefault("compact", "false"));
        boolean nonEmpty = Boolean.parseBoolean(query.getOrDefault("non_empty", compact ? "true" : "false"));

        ContainerInspectionSummary res = controller.inspectBlockEntity(x, y, z, side);
        sendResponse(exchange, 200, serializeContainer(res, nonEmpty, compact));
    }

    private void handleCheckpointCreate(HttpExchange exchange) throws IOException {
        Map<String, Object> json = SimpleJsonParser.parseObject(readBody(exchange));
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        gameplayController.validateMutationPermission(allowMutations);

        String cpId = SimpleJsonParser.getString(json, "checkpoint_id");
        if (cpId == null || cpId.isBlank()) cpId = "cp_" + System.currentTimeMillis();
        int minX = SimpleJsonParser.getInt(json, "min_x", SimpleJsonParser.getInt(json, "x1", 0));
        int minY = SimpleJsonParser.getInt(json, "min_y", SimpleJsonParser.getInt(json, "y1", 64));
        int minZ = SimpleJsonParser.getInt(json, "min_z", SimpleJsonParser.getInt(json, "z1", 0));
        int maxX = SimpleJsonParser.getInt(json, "max_x", SimpleJsonParser.getInt(json, "x2", minX));
        int maxY = SimpleJsonParser.getInt(json, "max_y", SimpleJsonParser.getInt(json, "y2", minY));
        int maxZ = SimpleJsonParser.getInt(json, "max_z", SimpleJsonParser.getInt(json, "z2", minZ));
        boolean includePlayer = SimpleJsonParser.getBoolean(json, "include_player", true);

        WorldCheckpointSummary res = controller.createWorldCheckpoint(
            cpId, minX, minY, minZ, maxX, maxY, maxZ, includePlayer
        );
        sendResponse(exchange, res.success() ? 200 : 400, serializeCheckpointSummary(res));
    }

    private void handleCheckpointRollback(HttpExchange exchange) throws IOException {
        Map<String, Object> json = SimpleJsonParser.parseObject(readBody(exchange));
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        gameplayController.validateMutationPermission(allowMutations);

        String cpId = SimpleJsonParser.getString(json, "checkpoint_id");
        WorldRollbackResult res = controller.rollbackWorldCheckpoint(cpId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", res.success() ? "OK" : "FAILED");
        out.put("success", res.success());
        out.put("checkpoint_id", res.checkpointId());
        out.put("restored_blocks", res.restoredBlocks());
        out.put("restored_block_entities", res.restoredBlockEntities());
        out.put("restored_player", res.restoredPlayer());
        out.put("removed_entities", res.removedEntities());
        out.put("duration_ms", res.durationMs());
        if (res.error() != null) out.put("error", res.error());
        sendResponse(exchange, res.success() ? 200 : 400, SimpleJsonParser.toJson(out));
    }

    private void handleCheckpointList(HttpExchange exchange) throws IOException {
        List<WorldCheckpointSummary> list = controller.listWorldCheckpoints();
        List<Map<String, Object>> items = new ArrayList<>(list.size());
        for (WorldCheckpointSummary cp : list) {
            items.add(SimpleJsonParser.parseObjectSafe(serializeCheckpointSummary(cp)));
        }
        sendResponse(exchange, 200, SimpleJsonParser.toJson(Map.of("count", items.size(), "checkpoints", items)));
    }

    private static String serializeCheckpointSummary(WorldCheckpointSummary res) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", res.success() ? "OK" : "FAILED");
        out.put("success", res.success());
        out.put("checkpoint_id", res.checkpointId());
        if (res.minPos() != null) {
            out.put("min_pos", Map.of("x", res.minPos().x(), "y", res.minPos().y(), "z", res.minPos().z()));
        }
        if (res.maxPos() != null) {
            out.put("max_pos", Map.of("x", res.maxPos().x(), "y", res.maxPos().y(), "z", res.maxPos().z()));
        }
        out.put("block_count", res.blockCount());
        out.put("block_entity_count", res.blockEntityCount());
        out.put("includes_player", res.includesPlayer());
        out.put("created_tick", res.createdTick());
        out.put("timestamp_ms", res.timestampMs());
        if (res.error() != null) out.put("error", res.error());
        return SimpleJsonParser.toJson(out);
    }

    private void handleEntityScan(HttpExchange exchange) throws IOException {
        Map<String, String> params;
        if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            params = parseSimpleJson(readBody(exchange));
        } else {
            params = parseQuery(exchange.getRequestURI().getQuery());
        }

        Double ox = parseDoubleOrNull(params, "origin_x", "originX");
        Double oy = parseDoubleOrNull(params, "origin_y", "originY");
        Double oz = parseDoubleOrNull(params, "origin_z", "originZ");
        Double r = params.containsKey("radius") ? Double.valueOf(params.get("radius")) : 32.0;
        String cat = params.get("category");
        String type = params.getOrDefault("entity_type", params.get("entityType"));
        Integer lim = params.containsKey("limit") ? Integer.valueOf(params.get("limit")) : 64;

        PerceptionPayloads.EntityScanRequest req = new PerceptionPayloads.EntityScanRequest(ox, oy, oz, r, cat, type, lim);
        PerceptionPayloads.EntityScanResponse res = controller.scanEntities(req);
        sendResponse(exchange, 200, serializeEntityScan(res));
    }

    private void handleEntityInspect(HttpExchange exchange) throws IOException {
        Map<String, String> query = parseQuery(exchange.getRequestURI().getQuery());
        String uuid = query.get("uuid");
        if (uuid == null || uuid.isBlank()) {
            sendResponse(exchange, 400, "{\"status\":\"ERROR\",\"message\":\"Missing required 'uuid' parameter\"}");
            return;
        }

        EntityInspectionSummary res = controller.inspectEntity(uuid);
        if (res == null) {
            sendResponse(exchange, 404, "{\"status\":\"NOT_FOUND\",\"message\":\"Entity with UUID " + uuid + " not found\"}");
        } else {
            sendResponse(exchange, 200, serializeEntity(res));
        }
    }

    private void handleEntityTrack(HttpExchange exchange) throws IOException {
        Map<String, String> json = parseSimpleJson(readBody(exchange));
        String uuid = json.get("uuid");
        if (uuid == null || uuid.isBlank()) {
            sendResponse(exchange, 400, "{\"status\":\"ERROR\",\"message\":\"Missing required 'uuid' parameter\"}");
            return;
        }

        PerceptionPayloads.EntityTrackRequest req = new PerceptionPayloads.EntityTrackRequest(uuid);
        PerceptionPayloads.EntityTrackResponse res = controller.trackEntity(req);
        sendResponse(exchange, 200, serializeEntityTrack(res));
    }

    private void handleSpatialQuery(HttpExchange exchange) throws IOException {
        Map<String, String> json = parseSimpleJson(readBody(exchange));
        int ox = json.containsKey("origin_x") ? Integer.parseInt(json.get("origin_x")) : (json.containsKey("originX") ? Integer.parseInt(json.get("originX")) : 0);
        int oy = json.containsKey("origin_y") ? Integer.parseInt(json.get("origin_y")) : (json.containsKey("originY") ? Integer.parseInt(json.get("originY")) : 64);
        int oz = json.containsKey("origin_z") ? Integer.parseInt(json.get("origin_z")) : (json.containsKey("originZ") ? Integer.parseInt(json.get("originZ")) : 0);
        int radius = json.containsKey("radius") ? Integer.parseInt(json.get("radius")) : 8;
        boolean checkWalkable = Boolean.parseBoolean(json.getOrDefault("check_walkable", json.getOrDefault("checkWalkable", "true")));

        PerceptionPayloads.SpatialQueryRequest req = new PerceptionPayloads.SpatialQueryRequest(ox, oy, oz, radius, checkWalkable);
        PerceptionPayloads.SpatialQueryResponse res = controller.querySpatial(req);
        sendResponse(exchange, 200, serializeSpatialQuery(res));
    }

    private void handleRaycastQuery(HttpExchange exchange) throws IOException {
        Map<String, String> params;
        if ("POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            params = parseSimpleJson(readBody(exchange));
        } else {
            params = parseQuery(exchange.getRequestURI().getQuery());
        }

        Double maxDist = params.containsKey("max_distance") ? Double.parseDouble(params.get("max_distance")) : 20.0;
        Boolean includeFluids = Boolean.parseBoolean(params.getOrDefault("include_fluids", "false"));
        Boolean includeEntities = Boolean.parseBoolean(params.getOrDefault("include_entities", "true"));

        Position3D origin = null;
        if (params.containsKey("origin_x") && params.containsKey("origin_y") && params.containsKey("origin_z")) {
            origin = new Position3D(
                Double.parseDouble(params.get("origin_x")),
                Double.parseDouble(params.get("origin_y")),
                Double.parseDouble(params.get("origin_z"))
            );
        }

        Position3D dir = null;
        if (params.containsKey("dir_x") && params.containsKey("dir_y") && params.containsKey("dir_z")) {
            dir = new Position3D(
                Double.parseDouble(params.get("dir_x")),
                Double.parseDouble(params.get("dir_y")),
                Double.parseDouble(params.get("dir_z"))
            );
        }

        PerceptionPayloads.RaycastRequest req = new PerceptionPayloads.RaycastRequest(origin, dir, maxDist, includeFluids, includeEntities);
        RaycastInspectionSummary res = controller.queryRaycast(req);
        sendResponse(exchange, 200, serializeRaycast(res));
    }

    private void handlePlayerPerception(HttpExchange exchange) throws IOException {
        PlayerPerceptionSummary res = controller.getPlayerPerception();
        if (res == null) {
            sendResponse(exchange, 503, "{\"status\":\"ERROR\",\"message\":\"Player perception unavailable (player not in game)\"}");
        } else {
            sendResponse(exchange, 200, serializePlayerPerception(res));
        }
    }

    private void handleNavigationInspect(HttpExchange exchange) throws IOException {
        Map<String, String> json = parseSimpleJson(readBody(exchange));
        Position3D start = null;
        if (json.containsKey("start_x") && json.containsKey("start_y") && json.containsKey("start_z")) {
            start = new Position3D(Double.parseDouble(json.get("start_x")), Double.parseDouble(json.get("start_y")), Double.parseDouble(json.get("start_z")));
        }
        Position3D dest = new Position3D(
            Double.parseDouble(json.getOrDefault("dest_x", json.getOrDefault("destination_x", "0"))),
            Double.parseDouble(json.getOrDefault("dest_y", json.getOrDefault("destination_y", "64"))),
            Double.parseDouble(json.getOrDefault("dest_z", json.getOrDefault("destination_z", "0")))
        );

        PerceptionPayloads.NavigationRequest req = new PerceptionPayloads.NavigationRequest(start, dest, 100, true, true, false);
        NavigationPathSummary res = controller.inspectNavigation(req);
        sendResponse(exchange, 200, serializeNavigation(res));
    }

    private void handleObservationSnapshot(HttpExchange exchange) throws IOException {
        Map<String, String> json = parseSimpleJson(readBody(exchange));
        int minX = json.containsKey("min_x") ? Integer.parseInt(json.get("min_x")) : 95;
        int minY = json.containsKey("min_y") ? Integer.parseInt(json.get("min_y")) : 60;
        int minZ = json.containsKey("min_z") ? Integer.parseInt(json.get("min_z")) : -205;
        int maxX = json.containsKey("max_x") ? Integer.parseInt(json.get("max_x")) : 110;
        int maxY = json.containsKey("max_y") ? Integer.parseInt(json.get("max_y")) : 70;
        int maxZ = json.containsKey("max_z") ? Integer.parseInt(json.get("max_z")) : -190;
        String customId = json.get("custom_id");

        PerceptionPayloads.ObservationSnapshotRequest req = new PerceptionPayloads.ObservationSnapshotRequest(minX, minY, minZ, maxX, maxY, maxZ, customId);
        ObservationSnapshotSummary res = controller.createObservationSnapshot(req);
        sendResponse(exchange, 200, serializeSnapshot(res));
    }

    private void handleObservationDiff(HttpExchange exchange) throws IOException {
        Map<String, String> json = parseSimpleJson(readBody(exchange));
        String baseId = json.getOrDefault("base_snapshot_id", json.get("baseSnapshotId"));
        String targetId = json.getOrDefault("target_snapshot_id", json.get("targetSnapshotId"));

        PerceptionPayloads.ObservationDiffRequest req = new PerceptionPayloads.ObservationDiffRequest(baseId, targetId, null, null, null, null, null, null);
        ObservationDiffSummary res = controller.diffObservationSnapshots(req);
        sendResponse(exchange, 200, serializeDiff(res));
    }

    // ==========================================
    // JSON Serialization Helpers
    // ==========================================

    public static String serializeMetadata(PerceptionMetadata m) {
        if (m == null) return "null";
        return "{\"status\":\"" + m.status() + "\",\"timestamp\":" + m.timestamp() +
               ",\"dimension\":\"" + escape(m.dimension()) + "\",\"provenance\":\"" + escape(m.provenance()) +
               "\",\"message\":" + (m.message() == null ? "null" : "\"" + escape(m.message()) + "\"") + "}";
    }

    public static String serializeBoundingBox(BoundingBoxSummary b) {
        if (b == null) return "null";
        return "{\"min_x\":" + b.minX() + ",\"min_y\":" + b.minY() + ",\"min_z\":" + b.minZ() +
               ",\"max_x\":" + b.maxX() + ",\"max_y\":" + b.maxY() + ",\"max_z\":" + b.maxZ() + "}";
    }

    public static String serializePosition(Position3D p) {
        if (p == null) return "null";
        return "{\"x\":" + p.x() + ",\"y\":" + p.y() + ",\"z\":" + p.z() + "}";
    }

    public static String serializeBlock(BlockInspectionSummary b) {
        if (b == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"position\":").append(serializePosition(b.position())).append(",")
          .append("\"block_id\":\"").append(escape(b.blockId())).append("\",")
          .append("\"namespace\":\"").append(escape(b.namespace())).append("\",")
          .append("\"solid\":").append(b.solid()).append(",")
          .append("\"transparent\":").append(b.transparent()).append(",")
          .append("\"air\":").append(b.air()).append(",")
          .append("\"liquid\":").append(b.liquid()).append(",")
          .append("\"replaceable\":").append(b.replaceable()).append(",")
          .append("\"flammable\":").append(b.flammable()).append(",")
          .append("\"requires_tool\":").append(b.requiresTool()).append(",")
          .append("\"hardness\":").append(b.hardness()).append(",")
          .append("\"light_level\":").append(b.lightLevel()).append(",")
          .append("\"block_light\":").append(b.blockLight()).append(",")
          .append("\"sky_light\":").append(b.skyLight()).append(",")
          .append("\"block_entity_type\":").append(b.blockEntityType() == null ? "null" : "\"" + escape(b.blockEntityType()) + "\"").append(",")
          .append("\"harvestable\":").append(b.harvestableWithCurrentTool()).append(",")
          .append("\"effective_tool\":").append(b.effectiveTool() == null ? "null" : "\"" + escape(b.effectiveTool()) + "\"").append(",")
          .append("\"chunk_location\":{\"chunk_x\":").append(b.chunkLocation().chunkX()).append(",\"chunk_z\":").append(b.chunkLocation().chunkZ()).append(",\"loaded\":").append(b.chunkLocation().loaded()).append("},")
          .append("\"properties\":{");

        int pi = 0;
        for (Map.Entry<String, String> e : b.properties().entrySet()) {
            if (pi > 0) sb.append(",");
            sb.append("\"").append(escape(e.getKey())).append("\":\"").append(escape(e.getValue())).append("\"");
            pi++;
        }
        sb.append("},")
          .append("\"collision_boxes\":[");
        for (int i = 0; i < b.collisionBoxes().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeBoundingBox(b.collisionBoxes().get(i)));
        }
        sb.append("],")
          .append("\"outline_boxes\":[");
        for (int i = 0; i < b.outlineBoxes().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeBoundingBox(b.outlineBoxes().get(i)));
        }
        sb.append("],")
          .append("\"fluid_state\":{\"fluid_id\":\"").append(escape(b.fluidState().fluidId())).append("\",\"level\":").append(b.fluidState().level()).append(",\"is_still\":").append(b.fluidState().isStill()).append(",\"empty\":").append(b.fluidState().empty()).append("},")
          .append("\"metadata\":").append(serializeMetadata(b.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeContainer(ContainerInspectionSummary c) {
        return serializeContainer(c, false, false);
    }

    public static String serializeContainer(ContainerInspectionSummary c, boolean nonEmpty, boolean compact) {
        if (c == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"position\":").append(serializePosition(c.position())).append(",")
          .append("\"block_entity_type\":\"").append(escape(c.blockEntityType())).append("\",")
          .append("\"custom_name\":").append(c.customName() == null ? "null" : "\"" + escape(c.customName()) + "\"").append(",")
          .append("\"size\":").append(c.size()).append(",");
        if (!compact || c.cookTime() != null) sb.append("\"cook_time\":").append(c.cookTime()).append(",");
        if (!compact || c.cookTimeTotal() != null) sb.append("\"cook_time_total\":").append(c.cookTimeTotal()).append(",");
        if (!compact || c.burnTime() != null) sb.append("\"burn_time\":").append(c.burnTime()).append(",");
        if (!compact || c.fuelTime() != null) sb.append("\"fuel_time\":").append(c.fuelTime()).append(",");
        if (!compact || c.energyStored() != null) sb.append("\"energy_stored\":").append(c.energyStored()).append(",");
        if (!compact || c.energyMax() != null) sb.append("\"energy_max\":").append(c.energyMax()).append(",");
        sb.append("\"slots\":[");

        int written = 0;
        for (int i = 0; i < c.slots().size(); i++) {
            ContainerSlotSummary s = c.slots().get(i);
            if (nonEmpty && (s.itemId() == null || "minecraft:air".equals(s.itemId()) || s.count() <= 0)) {
                continue;
            }
            if (written > 0) sb.append(",");
            sb.append("{\"slot\":").append(s.slot())
              .append(",\"item_id\":\"").append(escape(s.itemId())).append("\"")
              .append(",\"count\":").append(s.count())
              .append(",\"max_count\":").append(s.maxCount());
            if (!compact || s.customName() != null) {
                sb.append(",\"custom_name\":").append(s.customName() == null ? "null" : "\"" + escape(s.customName()) + "\"");
            }
            sb.append("}");
            written++;
        }
        sb.append("],")
          .append("\"storage_source\":").append(c.storageSource() == null ? "null" : "\"" + escape(c.storageSource()) + "\"").append(",")
          .append("\"storage_side\":").append(c.storageSide() == null ? "null" : "\"" + escape(c.storageSide()) + "\"");
        if (!compact || c.nbtSnbt() != null) {
            sb.append(",\"nbt_snbt\":").append(c.nbtSnbt() == null ? "null" : "\"" + escape(c.nbtSnbt()) + "\"");
        }
        if (!compact || c.nbtJson() != null) {
            sb.append(",\"nbt\":").append(c.nbtJson() == null ? "null" : c.nbtJson());
        }
        sb.append(",\"metadata\":").append(serializeMetadata(c.metadata())).append("}");
        return sb.toString();
    }

    public static String serializeEntity(EntityInspectionSummary e) {
        if (e == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"uuid\":\"").append(escape(e.uuid())).append("\",")
          .append("\"entity_type\":\"").append(escape(e.entityType())).append("\",")
          .append("\"category\":\"").append(escape(e.category())).append("\",")
          .append("\"custom_name\":").append(e.customName() == null ? "null" : "\"" + escape(e.customName()) + "\"").append(",")
          .append("\"position\":").append(serializePosition(e.position())).append(",")
          .append("\"velocity\":").append(serializePosition(e.velocity())).append(",")
          .append("\"rotation\":{\"yaw\":").append(e.rotation().yaw()).append(",\"pitch\":").append(e.rotation().pitch()).append("},")
          .append("\"head_yaw\":").append(e.headYaw()).append(",")
          .append("\"bounding_box\":").append(serializeBoundingBox(e.boundingBox())).append(",")
          .append("\"width\":").append(e.width()).append(",")
          .append("\"height\":").append(e.height()).append(",")
          .append("\"on_ground\":").append(e.onGround()).append(",")
          .append("\"in_water\":").append(e.inWater()).append(",")
          .append("\"in_lava\":").append(e.inLava()).append(",")
          .append("\"glowing\":").append(e.glowing()).append(",")
          .append("\"invisible\":").append(e.invisible()).append(",")
          .append("\"is_sneaking\":").append(e.isSneaking()).append(",")
          .append("\"is_sprinting\":").append(e.isSprinting()).append(",")
          .append("\"is_alive\":").append(e.isAlive()).append(",")
          .append("\"health\":").append(e.health()).append(",")
          .append("\"max_health\":").append(e.maxHealth()).append(",")
          .append("\"absorption\":").append(e.absorption()).append(",")
          .append("\"air\":").append(e.air()).append(",")
          .append("\"distance_to_player\":").append(e.distanceToPlayer()).append(",")
          .append("\"line_of_sight_to_player\":").append(e.lineOfSightToPlayer()).append(",")
          .append("\"reachable_by_player\":").append(e.reachableByPlayer()).append(",")
          .append("\"main_hand\":{\"item_id\":\"").append(escape(e.mainHand().itemId())).append("\",\"count\":").append(e.mainHand().count()).append("},")
          .append("\"off_hand\":{\"item_id\":\"").append(escape(e.offHand().itemId())).append("\",\"count\":").append(e.offHand().count()).append("},");

        if (e.droppedItem() != null) {
            sb.append("\"dropped_item\":{\"item_id\":\"").append(escape(e.droppedItem().itemId())).append("\",\"count\":").append(e.droppedItem().count()).append("},");
        }

        sb.append("\"metadata\":").append(serializeMetadata(e.metadata())).append("}");
        return sb.toString();
    }

    public static String serializeRaycast(RaycastInspectionSummary r) {
        if (r == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"hit_type\":\"").append(escape(r.hitType())).append("\",")
          .append("\"distance\":").append(r.distance()).append(",")
          .append("\"hit_pos\":").append(serializePosition(r.hitPos())).append(",")
          .append("\"hit_face\":").append(r.hitFace() == null ? "null" : "\"" + escape(r.hitFace()) + "\"").append(",")
          .append("\"block_pos\":").append(serializePosition(r.blockPos())).append(",")
          .append("\"inside_block\":").append(r.insideBlock()).append(",")
          .append("\"block\":").append(serializeBlock(r.block())).append(",")
          .append("\"entity\":").append(serializeEntity(r.entity())).append(",")
          .append("\"metadata\":").append(serializeMetadata(r.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializePlayerPerception(PlayerPerceptionSummary p) {
        if (p == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"position\":").append(serializePosition(p.position())).append(",")
          .append("\"eye_position\":").append(serializePosition(p.eyePosition())).append(",")
          .append("\"camera_position\":").append(serializePosition(p.cameraPosition())).append(",")
          .append("\"rotation\":{\"yaw\":").append(p.rotation().yaw()).append(",\"pitch\":").append(p.rotation().pitch()).append("},")
          .append("\"look_vector\":").append(serializePosition(p.lookVector())).append(",")
          .append("\"width\":").append(p.width()).append(",")
          .append("\"height\":").append(p.height()).append(",")
          .append("\"interaction_reach\":").append(p.interactionReach()).append(",")
          .append("\"attack_reach\":").append(p.attackReach()).append(",")
          .append("\"on_ground\":").append(p.onGround()).append(",")
          .append("\"in_water\":").append(p.inWater()).append(",")
          .append("\"in_lava\":").append(p.inLava()).append(",")
          .append("\"is_submerged\":").append(p.isSubmerged()).append(",")
          .append("\"is_climbing\":").append(p.isClimbing()).append(",")
          .append("\"is_gliding\":").append(p.isGliding()).append(",")
          .append("\"is_swimming\":").append(p.isSwimming()).append(",")
          .append("\"is_flying\":").append(p.isFlying()).append(",")
          .append("\"has_horizontal_collision\":").append(p.hasHorizontalCollision()).append(",")
          .append("\"has_vertical_collision\":").append(p.hasVerticalCollision()).append(",")
          .append("\"velocity\":").append(serializePosition(p.velocity())).append(",")
          .append("\"horizontal_speed\":").append(p.horizontalSpeed()).append(",")
          .append("\"vertical_speed\":").append(p.verticalSpeed()).append(",")
          .append("\"crosshair_target\":").append(serializeRaycast(p.crosshairTarget())).append(",")
          .append("\"metadata\":").append(serializeMetadata(p.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeNavigation(NavigationPathSummary nav) {
        if (nav == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"start\":").append(serializePosition(nav.start())).append(",")
          .append("\"destination\":").append(serializePosition(nav.destination())).append(",")
          .append("\"path_found\":").append(nav.pathFound()).append(",")
          .append("\"total_distance\":").append(nav.totalDistance()).append(",")
          .append("\"requires_jump\":").append(nav.requiresJump()).append(",")
          .append("\"requires_climb\":").append(nav.requiresClimb()).append(",")
          .append("\"requires_swim\":").append(nav.requiresSwim()).append(",")
          .append("\"node_count\":").append(nav.nodeCount()).append(",")
          .append("\"waypoints\":[");
        for (int i = 0; i < nav.waypoints().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializePosition(nav.waypoints().get(i)));
        }
        sb.append("],")
          .append("\"hazard_warnings\":[");
        for (int i = 0; i < nav.hazardWarnings().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escape(nav.hazardWarnings().get(i))).append("\"");
        }
        sb.append("],")
          .append("\"metadata\":").append(serializeMetadata(nav.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeRegionScan(PerceptionPayloads.RegionScanResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"total_scanned\":").append(r.totalScanned()).append(",")
          .append("\"returned_count\":").append(r.returnedCount()).append(",")
          .append("\"truncated\":").append(r.truncated()).append(",")
          .append("\"has_more\":").append(r.hasMore()).append(",")
          .append("\"next_offset\":").append(r.nextOffset()).append(",")
          .append("\"blocks\":[");
        for (int i = 0; i < r.blocks().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeBlock(r.blocks().get(i)));
        }
        sb.append("],")
          .append("\"metadata\":").append(serializeMetadata(r.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeBlockSearch(PerceptionPayloads.BlockSearchResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"total_found\":").append(r.totalFound()).append(",")
          .append("\"matches\":[");
        for (int i = 0; i < r.matches().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeBlock(r.matches().get(i)));
        }
        sb.append("],")
          .append("\"metadata\":").append(serializeMetadata(r.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeBlockWatch(PerceptionPayloads.BlockWatchResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"x\":").append(r.x()).append(",")
          .append("\"y\":").append(r.y()).append(",")
          .append("\"z\":").append(r.z()).append(",")
          .append("\"has_changed\":").append(r.hasChanged()).append(",")
          .append("\"previous_block_id\":").append(r.previousBlockId() == null ? "null" : "\"" + escape(r.previousBlockId()) + "\"").append(",")
          .append("\"current_block_id\":").append(r.currentBlockId() == null ? "null" : "\"" + escape(r.currentBlockId()) + "\"").append(",")
          .append("\"current_block\":").append(serializeBlock(r.currentBlock())).append(",")
          .append("\"metadata\":").append(serializeMetadata(r.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeEntityScan(PerceptionPayloads.EntityScanResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"total_found\":").append(r.totalFound()).append(",")
          .append("\"entities\":[");
        for (int i = 0; i < r.entities().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeEntity(r.entities().get(i)));
        }
        sb.append("],")
          .append("\"metadata\":").append(serializeMetadata(r.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeEntityTrack(PerceptionPayloads.EntityTrackResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"uuid\":\"").append(escape(r.uuid())).append("\",")
          .append("\"tracked\":").append(r.tracked()).append(",")
          .append("\"is_alive\":").append(r.isAlive()).append(",")
          .append("\"position\":").append(serializePosition(r.position())).append(",")
          .append("\"velocity\":").append(serializePosition(r.velocity())).append(",")
          .append("\"distance_to_player\":").append(r.distanceToPlayer()).append(",")
          .append("\"entity\":").append(serializeEntity(r.entity())).append(",")
          .append("\"metadata\":").append(serializeMetadata(r.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeSpatialQuery(PerceptionPayloads.SpatialQueryResponse r) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"origin\":").append(serializePosition(r.origin())).append(",")
          .append("\"radius\":").append(r.radius()).append(",")
          .append("\"solid_count\":").append(r.solidCount()).append(",")
          .append("\"air_count\":").append(r.airCount()).append(",")
          .append("\"hazard_count\":").append(r.hazardCount()).append(",")
          .append("\"nodes\":[");
        for (int i = 0; i < r.nodes().size(); i++) {
            if (i > 0) sb.append(",");
            NavigationNodeSummary n = r.nodes().get(i);
            sb.append("{\"position\":").append(serializePosition(n.position()))
              .append(",\"walkable\":").append(n.walkable())
              .append(",\"hazard\":").append(n.hazard())
              .append(",\"hazard_type\":\"").append(escape(n.hazardType())).append("\"")
              .append(",\"solid_floor\":").append(n.solidFloor())
              .append(",\"clearance_height\":").append(n.clearanceHeight())
              .append(",\"is_stair\":").append(n.isStair())
              .append(",\"is_door\":").append(n.isOpenDoor())
              .append(",\"is_water\":").append(n.isWater())
              .append("}");
        }
        sb.append("],")
          .append("\"metadata\":").append(serializeMetadata(r.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeSnapshot(ObservationSnapshotSummary snap) {
        if (snap == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"snapshot_id\":\"").append(escape(snap.snapshotId())).append("\",")
          .append("\"timestamp\":").append(snap.timestamp()).append(",")
          .append("\"dimension\":\"").append(escape(snap.dimension())).append("\",")
          .append("\"bounding_box\":").append(serializeBoundingBox(snap.boundingBox())).append(",")
          .append("\"block_count\":").append(snap.blockCount()).append(",")
          .append("\"entity_count\":").append(snap.entityCount()).append(",")
          .append("\"content_hash\":\"").append(escape(snap.contentHash())).append("\",")
          .append("\"blocks\":[");
        for (int i = 0; i < snap.blocks().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeBlock(snap.blocks().get(i)));
        }
        sb.append("],")
          .append("\"entities\":[");
        for (int i = 0; i < snap.entities().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeEntity(snap.entities().get(i)));
        }
        sb.append("],")
          .append("\"metadata\":").append(serializeMetadata(snap.metadata()))
          .append("}");
        return sb.toString();
    }

    public static String serializeDiff(ObservationDiffSummary diff) {
        if (diff == null) return "null";
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"base_snapshot_id\":\"").append(escape(diff.baseSnapshotId())).append("\",")
          .append("\"target_snapshot_id\":\"").append(escape(diff.targetSnapshotId())).append("\",")
          .append("\"timestamp\":").append(diff.timestamp()).append(",")
          .append("\"added_blocks_count\":").append(diff.addedBlocksCount()).append(",")
          .append("\"removed_blocks_count\":").append(diff.removedBlocksCount()).append(",")
          .append("\"modified_blocks_count\":").append(diff.modifiedBlocksCount()).append(",")
          .append("\"changed_blocks\":[");
        for (int i = 0; i < diff.changedBlocks().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeBlock(diff.changedBlocks().get(i)));
        }
        sb.append("],")
          .append("\"added_entities_count\":").append(diff.addedEntitiesCount()).append(",")
          .append("\"removed_entities_count\":").append(diff.removedEntitiesCount()).append(",")
          .append("\"metadata\":").append(serializeMetadata(diff.metadata()))
          .append("}");
        return sb.toString();
    }

    private static String escape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }

    private void sendResponse(HttpExchange exchange, int code, String response) throws IOException {
        byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
        exchange.sendResponseHeaders(code, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    private String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8).trim();
        }
    }

    private Map<String, String> parseQuery(String query) {
        Map<String, String> map = new HashMap<>();
        if (query == null || query.isBlank()) return map;
        for (String param : query.split("&")) {
            String[] pair = param.split("=", 2);
            if (pair.length == 2) {
                map.put(pair[0].trim(), pair[1].trim());
            } else if (pair.length == 1) {
                map.put(pair[0].trim(), "");
            }
        }
        return map;
    }

    private Map<String, String> parseSimpleJson(String json) {
        Map<String, String> map = new HashMap<>();
        if (json == null || json.isBlank() || !json.startsWith("{")) return map;
        String content = json.trim().substring(1, json.trim().length() - 1);
        for (String pair : content.split(",")) {
            String[] kv = pair.split(":", 2);
            if (kv.length == 2) {
                String key = kv[0].trim().replace("\"", "");
                String val = kv[1].trim().replace("\"", "");
                map.put(key, val);
            }
        }
        return map;
    }

    private static Double parseDoubleOrNull(Map<String, String> map, String key1, String key2) {
        String val = map.get(key1);
        if (val == null && key2 != null) val = map.get(key2);
        if (val == null || val.isBlank()) return null;
        try {
            return Double.valueOf(val);
        } catch (Exception e) {
            return null;
        }
    }
}
