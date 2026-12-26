package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.gameplay.*;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.LiveErrorRingBuffer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class GameplayHandler implements HttpHandler {
    private final GameplayController controller;
    private final StateRevisionTracker revisionTracker = new StateRevisionTracker();

    public GameplayHandler(GameplayController controller) {
        this.controller = controller;
    }

    @Override
    public void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase();

        try {
            switch (path) {
                case "/api/v1/gameplay/state":
                    if ("GET".equals(method)) handleState(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/inventory":
                    if ("GET".equals(method)) handleInventory(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/look":
                    if ("POST".equals(method)) handleLook(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/input":
                    if ("POST".equals(method)) handleInput(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/action":
                    if ("POST".equals(method)) handleAction(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/inventory/equip":
                    if ("POST".equals(method)) handleEquip(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/inventory/give":
                case "/api/v1/gameplay/give":
                    if ("POST".equals(method)) handleGive(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/command":
                    if ("POST".equals(method)) handleCommand(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/commands/batch":
                    if ("POST".equals(method)) handleCommandsBatch(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/screenshot":
                    if ("POST".equals(method)) handleScreenshot(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/stop":
                    if ("POST".equals(method)) handleEmergencyStop(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;

                // GUI Controls
                case "/api/v1/gameplay/gui":
                    if ("GET".equals(method)) handleGuiState(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/gui/open":
                    if ("POST".equals(method)) handleGuiOpen(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/gui/close":
                    if ("POST".equals(method)) handleGuiClose(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/gui/slot":
                    if ("POST".equals(method)) handleGuiSlot(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/gui/button":
                    if ("POST".equals(method)) handleGuiButton(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/gui/text":
                    if ("POST".equals(method)) handleGuiText(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/gui/mouse":
                    if ("POST".equals(method)) handleGuiMouse(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/gui/act":
                    if ("POST".equals(method)) handleGuiAct(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;

                // Extended World Interactions
                case "/api/v1/gameplay/target":
                    if ("GET".equals(method)) handleTarget(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/look-at":
                    if ("POST".equals(method)) handleLookAt(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/block/mine":
                    if ("POST".equals(method)) handleMine(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/block/place":
                    if ("POST".equals(method)) handlePlace(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/block/interact":
                    if ("POST".equals(method)) handleBlockInteract(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/accessory/equip":
                    if ("POST".equals(method)) handleAccessoryEquip(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/inventory/hotbar":
                    if ("POST".equals(method)) handleHotbarSelect(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/chat":
                    if ("GET".equals(method)) handleChat(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/key":
                    if ("POST".equals(method)) handleKey(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/damage":
                    if ("POST".equals(method)) handleDamage(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;
                case "/api/v1/gameplay/health":
                    if ("POST".equals(method)) handleHealth(exchange);
                    else sendMethodNotAllowed(exchange);
                    break;

                default:
                    exchange.sendResponseHeaders(404, -1);
                    break;
            }
        } catch (SecurityException se) {
            sendResponse(exchange, 403, "{\"success\":false,\"error\":\"" + escape(se.getMessage()) + "\"}");
        } catch (IllegalArgumentException iae) {
            sendResponse(exchange, 400, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + escape(iae.getMessage()) + "\"}");
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"success\":false,\"error\":\"Internal error: " + escape(e.getMessage()) + "\"}");
        }
    }

    private void handleState(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQuery(exchange.getRequestURI().getQuery());
        boolean compact = Boolean.parseBoolean(q.getOrDefault("compact", "false"));
        boolean nonEmpty = Boolean.parseBoolean(q.getOrDefault("non_empty", compact ? "true" : "false"));
        Long sinceRev = parseLongOrNull(q.get("since_rev"));
        Set<String> fields = parseFields(q.get("fields"));
        PlayerStateSummary state = controller.getPlayerState();
        sendResponse(exchange, 200, serializePlayerStateStatic(
            controller.getAdapterType(), controller.isLive(), state, nonEmpty, compact, fields, sinceRev, revisionTracker
        ));
    }

    private void handleInventory(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQuery(exchange.getRequestURI().getQuery());
        boolean compact = Boolean.parseBoolean(q.getOrDefault("compact", "false"));
        boolean nonEmpty = Boolean.parseBoolean(q.getOrDefault("non_empty", compact ? "true" : "false"));
        Long sinceRev = parseLongOrNull(q.get("since_rev"));
        PlayerStateSummary state = controller.getPlayerState();
        String baseJson = serializeInventory(state.inventory(), nonEmpty, compact);
        Map<String, Object> parsed = SimpleJsonParser.parseObjectSafe(baseJson);
        long rev = revisionTracker.record("inventory", baseJson, parsed);
        if (sinceRev != null && sinceRev == rev) {
            sendResponse(exchange, 200, "{\"unchanged\":true,\"rev\":" + rev + "}");
            return;
        }
        String withRev = baseJson.substring(0, baseJson.length() - 1) + ",\"rev\":" + rev + "}";
        sendResponse(exchange, 200, withRev);
    }

    private void handleLook(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        float yaw = extractFloatField(body, "yaw", 0.0f);
        float pitch = extractFloatField(body, "pitch", 0.0f);

        GameplayActionResult res = controller.setPlayerLook(yaw, pitch, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleInput(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        float forward = extractFloatField(body, "forward", 0.0f);
        float sideways = extractFloatField(body, "sideways", 0.0f);
        boolean jump = extractBooleanField(body, "jump", false);
        boolean sneak = extractBooleanField(body, "sneak", false);
        boolean sprint = extractBooleanField(body, "sprint", false);
        int durationMs = extractIntField(body, "duration_ms", 100);

        GameplayActionResult res = controller.applyPlayerInput(forward, sideways, jump, sneak, sprint, durationMs, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleAction(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        String action = SimpleJsonParser.getString(json, "action");
        String hand = SimpleJsonParser.getString(json, "hand");
        int durationMs = SimpleJsonParser.getInt(json, "duration_ms", 100);
        boolean sneak = SimpleJsonParser.getBoolean(json, "sneak", false);

        GameplayActionResult res = controller.performPlayerAction(action, hand, durationMs, sneak, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleEquip(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        int sourceSlot = extractIntField(body, "source_slot", 0);
        String destination = extractField(body, "destination");

        GameplayActionResult res = controller.equipItem(sourceSlot, destination, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleGive(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        String itemId = SimpleJsonParser.getString(json, "item_id");
        int count = SimpleJsonParser.getInt(json, "count", 1);
        String customName = SimpleJsonParser.getString(json, "custom_name");
        List<String> lore = SimpleJsonParser.getStringList(json, "lore");
        Map<String, String> customData = SimpleJsonParser.getStringMap(json, "custom_data");
        String componentsSnbt = SimpleJsonParser.getString(json, "components_snbt");

        GameplayActionResult res = controller.giveItem(itemId, count, customName, lore, customData, componentsSnbt, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleDamage(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        float amount = extractFloatField(body, "amount", 1.0f);
        String damageType = extractField(body, "damage_type");
        if (damageType == null || damageType.isBlank()) damageType = "generic";

        GameplayActionResult res = controller.damagePlayer(amount, damageType, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleHealth(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        float health = extractFloatField(body, "health", 20.0f);

        GameplayActionResult res = controller.setPlayerHealth(health, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleCommand(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        String command = SimpleJsonParser.getString(json, "command");

        GameplayActionResult res = controller.executeCommand(command, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleCommandsBatch(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        boolean stopOnError = SimpleJsonParser.getBoolean(json, "stop_on_error", false);
        boolean includeFeedback = SimpleJsonParser.getBoolean(json, "include_feedback", true);
        List<String> commands = SimpleJsonParser.getStringList(json, "commands");

        CommandBatchResult res = controller.executeCommandBatch(commands, stopOnError, includeFeedback, allowMutations);
        int statusCode = res.error() != null && res.results().isEmpty() ? 400 : 200;
        sendResponse(exchange, statusCode, serializeCommandBatch(res));
    }

    private void handleScreenshot(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObjectSafe(body);
        String prefix = SimpleJsonParser.getString(json, "filename_prefix");
        String crop = SimpleJsonParser.getString(json, "crop");
        if (crop == null || crop.isBlank()) crop = "full";
        int cropMargin = SimpleJsonParser.getInt(json, "crop_margin", 24);
        boolean annotate = SimpleJsonParser.getBoolean(json, "annotate", false);
        boolean annotateEmptySlots = SimpleJsonParser.getBoolean(json, "annotate_empty_slots", false);
        boolean grid = SimpleJsonParser.getBoolean(json, "grid", false);

        ScreenshotSummary shot = controller.captureScreenshot(prefix, crop, cropMargin, annotate, annotateEmptySlots, grid);
        if (shot.success()) {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("status", "OK");
            out.put("success", true);
            out.put("filename", shot.filename());
            out.put("path", shot.path());
            out.put("width", shot.width());
            out.put("height", shot.height());
            out.put("original_width", shot.originalWidth());
            out.put("original_height", shot.originalHeight());
            out.put("cropped", shot.cropped());
            out.put("annotated", shot.annotated());
            out.put("scale_factor", shot.scaleFactor());
            if (shot.legend() != null && !shot.legend().isEmpty()) {
                out.put("legend", shot.legend());
            }
            out.put("timestamp", shot.timestamp());
            sendResponse(exchange, 200, SimpleJsonParser.toJson(out));
        } else {
            sendResponse(exchange, 500, "{\"status\":\"FAILED\",\"success\":false,\"error\":\"" + escape(shot.error()) + "\"}");
        }
    }

    private void handleEmergencyStop(HttpExchange exchange) throws IOException {
        GameplayActionResult res = controller.emergencyStop();
        sendResponse(exchange, 200, "{\"status\":\"OK\",\"emergency_stop\":true,\"message\":\"" + escape(res.message()) + "\"}");
    }

    // GUI Handlers
    private void handleGuiState(HttpExchange exchange) throws IOException {
        Map<String, String> q = parseQuery(exchange.getRequestURI().getQuery());
        boolean compact = Boolean.parseBoolean(q.getOrDefault("compact", "false"));
        boolean nonEmpty = Boolean.parseBoolean(q.getOrDefault("non_empty", compact ? "true" : "false"));
        Long sinceRev = parseLongOrNull(q.get("since_rev"));
        Set<String> fields = parseFields(q.get("fields"));
        GuiStateSummary state = controller.getGuiState();
        sendResponse(exchange, 200, serializeGuiStateStatic(
            controller.getAdapterType(), controller.isLive(), state, nonEmpty, compact, fields, sinceRev, revisionTracker
        ));
    }

    private void handleGuiOpen(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        GameplayActionResult res = controller.openInventoryScreen(allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleGuiClose(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        GameplayActionResult res = controller.closeActiveScreen(allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleGuiSlot(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        int slotId = extractIntField(body, "slot_id", 0);
        int button = extractIntField(body, "button", 0);
        String actionType = extractField(body, "action_type");

        GameplayActionResult res = controller.clickGuiSlot(slotId, button, actionType, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleGuiButton(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        int widgetIndex = extractIntField(body, "widget_index", -1);
        String widgetLabel = extractField(body, "widget_label");

        GameplayActionResult res = controller.clickGuiButton(widgetIndex, widgetLabel, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleGuiText(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        String text = SimpleJsonParser.getString(json, "text");

        GameplayActionResult res = controller.writeGuiText(text, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleGuiMouse(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        double x = SimpleJsonParser.getDouble(json, "x", 0.0);
        double y = SimpleJsonParser.getDouble(json, "y", 0.0);
        int button = SimpleJsonParser.getInt(json, "button", 0);
        String action = SimpleJsonParser.getString(json, "action");
        if (action == null || action.isBlank()) {
            action = "CLICK";
        }
        double scrollDelta = SimpleJsonParser.getDouble(json, "scroll_delta", 0.0);
        double horizontalDelta = SimpleJsonParser.getDouble(json, "horizontal_delta", 0.0);
        boolean shift = SimpleJsonParser.getBoolean(json, "shift", false);
        boolean ctrl = SimpleJsonParser.getBoolean(json, "ctrl", false);

        GameplayActionResult res = controller.guiMouseInteract(
            x, y, button, action, scrollDelta, horizontalDelta, shift, ctrl, allowMutations
        );
        sendActionResult(exchange, res);
    }

    private void handleGuiAct(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        String selector = SimpleJsonParser.getString(json, "selector");
        int button = SimpleJsonParser.getInt(json, "button", 0);
        String action = SimpleJsonParser.getString(json, "action");
        if (action == null || action.isBlank()) action = "CLICK";
        double scrollDelta = SimpleJsonParser.getDouble(json, "scroll_delta", 0.0);
        double horizontalDelta = SimpleJsonParser.getDouble(json, "horizontal_delta", 0.0);
        boolean shift = SimpleJsonParser.getBoolean(json, "shift", false);
        boolean ctrl = SimpleJsonParser.getBoolean(json, "ctrl", false);
        int waitTicks = SimpleJsonParser.getInt(json, "wait_ticks", 2);

        GuiActResult res = controller.guiAct(selector, button, action, scrollDelta, horizontalDelta, shift, ctrl, waitTicks, allowMutations);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", res.success() ? "OK" : "FAILED");
        out.put("success", res.success());
        out.put("action", "GUI_ACT");
        out.put("adapter_type", controller.getAdapterType());
        out.put("is_live", controller.isLive());
        out.put("selector", res.selector());
        out.put("matched_kind", res.matchedKind());
        out.put("matched_x", res.matchedX());
        out.put("matched_y", res.matchedY());
        out.put("handled", res.handled());
        out.put("screen_before", res.screenBefore());
        out.put("screen_after", res.screenAfter());
        out.put("screen_type_after", res.screenTypeAfter());
        if (res.tooltipBefore() != null) out.put("tooltip_before", res.tooltipBefore());
        if (res.tooltipAfter() != null) out.put("tooltip_after", res.tooltipAfter());
        out.put("slot_deltas", res.slotDeltas() != null ? res.slotDeltas() : List.of());
        if (res.error() != null) out.put("error", res.error());
        appendPiggybackErrors(out);
        sendResponse(exchange, res.success() ? 200 : 400, SimpleJsonParser.toJson(out));
    }

    // World & Target Handlers
    private void handleTarget(HttpExchange exchange) throws IOException {
        TargetSummary target = controller.getTarget();
        sendResponse(exchange, 200, serializeTarget(target));
    }

    private void handleLookAt(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        float x = extractFloatField(body, "x", 0.0f);
        float y = extractFloatField(body, "y", 0.0f);
        float z = extractFloatField(body, "z", 0.0f);

        GameplayActionResult res = controller.lookAt(x, y, z, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleMine(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        int x = extractIntField(body, "x", 0);
        int y = extractIntField(body, "y", 0);
        int z = extractIntField(body, "z", 0);
        int durationMs = extractIntField(body, "duration_ms", 500);

        GameplayActionResult res = controller.mineBlock(x, y, z, durationMs, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handlePlace(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        int x = extractIntField(body, "x", 0);
        int y = extractIntField(body, "y", 0);
        int z = extractIntField(body, "z", 0);
        String face = extractField(body, "face");

        GameplayActionResult res = controller.placeBlock(x, y, z, face, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleBlockInteract(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        Map<String, Object> json = SimpleJsonParser.parseObject(body);
        boolean allowMutations = SimpleJsonParser.getBoolean(json, "allow_mutations", false);
        int x = SimpleJsonParser.getInt(json, "x", 0);
        int y = SimpleJsonParser.getInt(json, "y", 0);
        int z = SimpleJsonParser.getInt(json, "z", 0);
        String face = SimpleJsonParser.getString(json, "face");
        if (face == null || face.isBlank()) face = "up";
        String hand = SimpleJsonParser.getString(json, "hand");
        if (hand == null || hand.isBlank()) hand = "MAIN_HAND";
        boolean sneak = SimpleJsonParser.getBoolean(json, "sneak", false);
        boolean insideBlock = SimpleJsonParser.getBoolean(json, "inside_block", false);

        GameplayActionResult res = controller.interactBlock(x, y, z, face, hand, sneak, insideBlock, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleAccessoryEquip(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        int sourceSlot = extractIntField(body, "source_slot", 0);
        String slotName = extractField(body, "accessory_slot");

        GameplayActionResult res = controller.equipAccessory(sourceSlot, slotName, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleHotbarSelect(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        int slotIndex = extractIntField(body, "slot_index", extractIntField(body, "slot", 0));

        GameplayActionResult res = controller.selectHotbarSlot(slotIndex, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleChat(HttpExchange exchange) throws IOException {
        String queryStr = exchange.getRequestURI().getQuery();
        int limit = 50;
        String filterQuery = null;
        if (queryStr != null) {
            for (String param : queryStr.split("&")) {
                String[] kv = param.split("=", 2);
                if (kv.length == 2) {
                    if ("limit".equalsIgnoreCase(kv[0])) {
                        try { limit = Integer.parseInt(kv[1]); } catch (NumberFormatException ignored) {}
                    } else if ("query".equalsIgnoreCase(kv[0])) {
                        filterQuery = java.net.URLDecoder.decode(kv[1], StandardCharsets.UTF_8);
                    }
                }
            }
        }
        List<net.engineeringbridge.telemetry.ChatRingBuffer.ChatEntry> entries = controller.getRecentChat(limit, filterQuery);
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"adapter_type\":\"").append(controller.getAdapterType()).append("\",")
          .append("\"is_live\":").append(controller.isLive()).append(",")
          .append("\"count\":").append(entries.size()).append(",")
          .append("\"messages\":[");
        for (int i = 0; i < entries.size(); i++) {
            if (i > 0) sb.append(",");
            net.engineeringbridge.telemetry.ChatRingBuffer.ChatEntry e = entries.get(i);
            sb.append("{\"timestamp\":").append(e.timestampEpochMs())
              .append(",\"type\":\"").append(escape(e.type())).append("\"")
              .append(",\"sender\":").append(e.sender() == null ? "null" : "\"" + escape(e.sender()) + "\"")
              .append(",\"content\":\"").append(escape(e.content())).append("\"}");
        }
        sb.append("]}");
        sendResponse(exchange, 200, sb.toString());
    }

    private void handleKey(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        int keyCode = extractIntField(body, "key_code", 0);
        String keyName = extractField(body, "key_name");
        int durationMs = extractIntField(body, "duration_ms", 100);
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        GameplayActionResult res = controller.pressKey(keyCode, keyName, durationMs, allowMutations);
        sendActionResult(exchange, res);
    }

    private void sendActionResult(HttpExchange exchange, GameplayActionResult res) throws IOException {
        String adapter = controller.getAdapterType();
        boolean isLive = controller.isLive();
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"status\":\"").append(res.success() ? "OK" : "FAILED").append("\",")
          .append("\"success\":").append(res.success()).append(",")
          .append("\"action\":\"").append(escape(res.action())).append("\",");
        if (res.success()) {
            sb.append("\"message\":\"").append(escape(res.message())).append("\",");
        } else {
            sb.append("\"error\":\"").append(escape(res.error())).append("\",");
        }
        sb.append("\"adapter_type\":\"").append(adapter).append("\",")
          .append("\"is_live\":").append(isLive);

        if (res.details() instanceof Map<?, ?> details) {
            if (details.get("feedback") instanceof List<?> fbList) {
                sb.append(",\"feedback\":[");
                for (int i = 0; i < fbList.size(); i++) {
                    if (i > 0) sb.append(",");
                    Object item = fbList.get(i);
                    sb.append("\"").append(escape(item != null ? String.valueOf(item) : "")).append("\"");
                }
                sb.append("]");
            }
            if (details.get("command_success") instanceof Boolean cs) {
                sb.append(",\"command_success\":").append(cs);
            }
            if (details.get("command_result") instanceof Number cr) {
                sb.append(",\"command_result\":").append(cr.intValue());
            }
            if (details.get("action_result") != null) {
                sb.append(",\"action_result\":\"").append(escape(String.valueOf(details.get("action_result")))).append("\"");
            }
            if (details.get("handled") instanceof Boolean h) {
                sb.append(",\"handled\":").append(h);
            }
            if (details.get("screen_before") != null) {
                sb.append(",\"screen_before\":\"").append(escape(String.valueOf(details.get("screen_before")))).append("\"");
            }
            if (details.get("screen_after") != null) {
                sb.append(",\"screen_after\":\"").append(escape(String.valueOf(details.get("screen_after")))).append("\"");
            }
        }
        String liveErrorsJson = buildPiggybackErrorsJson();
        if (liveErrorsJson != null) {
            sb.append(",\"live_errors\":").append(liveErrorsJson);
        }
        sb.append("}");
        sendResponse(exchange, res.success() ? 200 : 400, sb.toString());
    }

    private static List<Map<String, Object>> collectPiggybackErrors() {
        LiveErrorRingBuffer buf = BridgeRuntimeHooks.getErrorBuffer();
        if (buf == null) return List.of();
        List<LiveErrorRingBuffer.CapturedError> list = buf.drainUnreadForPiggyback(5);
        if (list.isEmpty()) return List.of();
        List<Map<String, Object>> out = new ArrayList<>(list.size());
        for (var e : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.id());
            m.put("level", e.level());
            m.put("logger", e.logger());
            m.put("exception_class", e.exceptionClass());
            m.put("message", e.message());
            m.put("count", e.count());
            if (!e.topFrames().isEmpty()) {
                m.put("top_frames", e.topFrames());
            }
            out.add(m);
        }
        return out;
    }

    private static void appendPiggybackErrors(Map<String, Object> map) {
        List<Map<String, Object>> errs = collectPiggybackErrors();
        if (!errs.isEmpty()) {
            map.put("live_errors", errs);
        }
    }

    private static String buildPiggybackErrorsJson() {
        List<Map<String, Object>> errs = collectPiggybackErrors();
        return errs.isEmpty() ? null : SimpleJsonParser.toJson(errs);
    }

    private String serializeCommandBatch(CommandBatchResult res) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"status\":\"").append(res.error() != null && res.results().isEmpty() ? "FAILED" : "OK").append("\",")
          .append("\"success\":").append(res.success()).append(",")
          .append("\"adapter_type\":\"").append(controller.getAdapterType()).append("\",")
          .append("\"is_live\":").append(controller.isLive()).append(",")
          .append("\"total\":").append(res.total()).append(",")
          .append("\"succeeded\":").append(res.succeeded()).append(",")
          .append("\"failed\":").append(res.failed()).append(",")
          .append("\"stopped_early\":").append(res.stoppedEarly()).append(",")
          .append("\"duration_ms\":").append(res.durationMs()).append(",")
          .append("\"error\":").append(res.error() == null ? "null" : "\"" + escape(res.error()) + "\"").append(",")
          .append("\"results\":[");
        for (int i = 0; i < res.results().size(); i++) {
            if (i > 0) sb.append(",");
            CommandExecutionResult r = res.results().get(i);
            sb.append("{\"index\":").append(r.index())
              .append(",\"command\":\"").append(escape(r.command())).append("\"")
              .append(",\"success\":").append(r.success())
              .append(",\"result_value\":").append(r.resultValue())
              .append(",\"feedback\":[");
            for (int j = 0; j < r.feedback().size(); j++) {
                if (j > 0) sb.append(",");
                sb.append("\"").append(escape(r.feedback().get(j))).append("\"");
            }
            sb.append("]}");
        }
        sb.append("]");
        String liveErrorsJson = buildPiggybackErrorsJson();
        if (liveErrorsJson != null) {
            sb.append(",\"live_errors\":").append(liveErrorsJson);
        }
        sb.append("}");
        return sb.toString();
    }

    private void sendMethodNotAllowed(HttpExchange exchange) throws IOException {
        exchange.sendResponseHeaders(405, -1);
    }

    private String readBody(HttpExchange exchange) throws IOException {
        try (InputStream is = exchange.getRequestBody()) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private void sendResponse(HttpExchange exchange, int statusCode, String responseJson) throws IOException {
        byte[] bytes = responseJson.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json");
        exchange.getResponseHeaders().set("X-Bridge-Adapter", controller.getAdapterType());
        exchange.sendResponseHeaders(statusCode, bytes.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(bytes);
        }
    }

    public String serializePlayerState(PlayerStateSummary s) {
        return serializePlayerStateStatic(
            controller.getAdapterType(), controller.isLive(), s, false, false, null, null, null
        );
    }

    public static String serializePlayerStateStatic(
        String adapter,
        boolean isLive,
        PlayerStateSummary s,
        boolean nonEmpty,
        boolean compact,
        Set<String> fields,
        Long sinceRev
    ) {
        return serializePlayerStateStatic(adapter, isLive, s, nonEmpty, compact, fields, sinceRev, null);
    }

    public static String serializePlayerStateStatic(
        String adapter,
        boolean isLive,
        PlayerStateSummary s,
        boolean nonEmpty,
        boolean compact,
        Set<String> fields,
        Long sinceRev,
        StateRevisionTracker tracker
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"adapter_type\":\"").append(adapter).append("\",")
          .append("\"is_live\":").append(isLive).append(",")
          .append("\"in_game\":").append(s.inGame()).append(",");

        if (!s.inGame()) {
            sb.append("\"player\":null,\"world\":null}");
            return sb.toString();
        }

        boolean wantAll = fields == null || fields.isEmpty();
        if (wantAll || fields.contains("player")) {
            sb.append("\"player\":{")
              .append("\"name\":\"").append(escape(s.playerName())).append("\",")
              .append("\"uuid\":\"").append(escape(s.uuid())).append("\",")
              .append("\"health\":").append(s.health()).append(",")
              .append("\"max_health\":").append(s.maxHealth()).append(",")
              .append("\"food_level\":").append(s.foodLevel()).append(",")
              .append("\"saturation\":").append(s.saturation()).append(",")
              .append("\"position\":{\"x\":").append(s.position().x()).append(",\"y\":").append(s.position().y()).append(",\"z\":").append(s.position().z()).append("},")
              .append("\"rotation\":{\"yaw\":").append(s.rotation().yaw()).append(",\"pitch\":").append(s.rotation().pitch()).append("},")
              .append("\"velocity\":{\"x\":").append(s.velocity().x()).append(",\"y\":").append(s.velocity().y()).append(",\"z\":").append(s.velocity().z()).append("},")
              .append("\"states\":{")
                .append("\"sprinting\":").append(s.states().sprinting()).append(",")
                .append("\"sneaking\":").append(s.states().sneaking()).append(",")
                .append("\"jumping\":").append(s.states().jumping()).append(",")
                .append("\"fall_flying\":").append(s.states().fallFlying()).append(",")
                .append("\"in_water\":").append(s.states().inWater()).append(",")
                .append("\"submerged\":").append(s.states().submerged())
              .append("},")
              .append("\"active_effects\":[");

            for (int i = 0; i < s.activeEffects().size(); i++) {
                if (i > 0) sb.append(",");
                StatusEffectSummary eff = s.activeEffects().get(i);
                sb.append("{\"id\":\"").append(escape(eff.id())).append("\",\"amplifier\":").append(eff.amplifier())
                  .append(",\"duration_ticks\":").append(eff.durationTicks()).append(",\"duration_seconds\":").append(eff.durationSeconds()).append("}");
            }
            sb.append("],")
              .append("\"inventory\":").append(serializeInventory(s.inventory(), nonEmpty, compact))
              .append("},");
        }

        if (wantAll || fields.contains("world")) {
            sb.append("\"world\":{")
              .append("\"name\":").append(s.worldName() == null ? "null" : "\"" + escape(s.worldName()) + "\"").append(",")
              .append("\"dimension\":").append(s.dimension() == null ? "null" : "\"" + escape(s.dimension()) + "\"").append(",")
              .append("\"is_paused\":").append(s.isPaused()).append(",")
              .append("\"current_screen\":").append(s.currentScreen() == null ? "null" : "\"" + escape(s.currentScreen()) + "\"")
              .append("}");
        } else {
            if (sb.charAt(sb.length() - 1) == ',') {
                sb.deleteCharAt(sb.length() - 1);
            }
        }
        sb.append("}");
        String canonical = sb.toString();
        if (tracker != null) {
            long rev = tracker.record("state", canonical, SimpleJsonParser.parseObjectSafe(canonical));
            if (sinceRev != null && sinceRev == rev) {
                return "{\"unchanged\":true,\"rev\":" + rev + "}";
            }
            return canonical.substring(0, canonical.length() - 1) + ",\"rev\":" + rev + "}";
        }
        return canonical;
    }

    public static String serializeInventory(InventorySummary inv) {
        return serializeInventory(inv, false, false);
    }

    public static String serializeInventory(InventorySummary inv, boolean nonEmpty, boolean compact) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"selected_slot\":").append(inv.selectedSlot()).append(",")
          .append("\"main_hand\":").append(serializeItemStack(inv.mainHand(), compact)).append(",")
          .append("\"off_hand\":").append(serializeItemStack(inv.offHand(), compact)).append(",")
          .append("\"armor\":{")
            .append("\"head\":").append(serializeItemStack(inv.armor().get("head"), compact)).append(",")
            .append("\"chest\":").append(serializeItemStack(inv.armor().get("chest"), compact)).append(",")
            .append("\"legs\":").append(serializeItemStack(inv.armor().get("legs"), compact)).append(",")
            .append("\"feet\":").append(serializeItemStack(inv.armor().get("feet"), compact))
          .append("},")
          .append("\"accessories\":[");

        int accWritten = 0;
        for (int i = 0; i < inv.accessories().size(); i++) {
            AccessorySlotSummary acc = inv.accessories().get(i);
            if (nonEmpty && (acc.item() == null || acc.item().isEmpty())) {
                continue;
            }
            if (accWritten > 0) sb.append(",");
            sb.append("{\"provider\":\"").append(escape(acc.provider())).append("\",\"slot_name\":\"").append(escape(acc.slotName()))
              .append("\",\"index\":").append(acc.index()).append(",\"item\":").append(serializeItemStack(acc.item(), compact)).append("}");
            accWritten++;
        }
        sb.append("],")
          .append("\"main_inventory\":[");

        int invWritten = 0;
        for (int i = 0; i < inv.mainInventory().size(); i++) {
            ItemStackSummary item = inv.mainInventory().get(i);
            if (nonEmpty && (item == null || item.isEmpty())) {
                continue;
            }
            if (invWritten > 0) sb.append(",");
            if (compact) {
                Map<String, Object> slotItem = SimpleJsonParser.parseObjectSafe(serializeItemStack(item, true));
                Map<String, Object> wrapper = new LinkedHashMap<>(slotItem);
                wrapper.put("slot", i);
                sb.append(SimpleJsonParser.toJson(wrapper));
            } else {
                sb.append(serializeItemStack(item, false));
            }
            invWritten++;
        }
        sb.append("]}");
        return sb.toString();
    }

    public String serializeGuiState(GuiStateSummary s) {
        return serializeGuiStateStatic(
            controller.getAdapterType(), controller.isLive(), s, false, false, null, null, null
        );
    }

    public static String serializeGuiStateStatic(
        String adapterType,
        boolean isLive,
        GuiStateSummary s,
        boolean nonEmpty,
        boolean compact,
        Set<String> fields,
        Long sinceRev,
        StateRevisionTracker tracker
    ) {
        boolean wantAll = fields == null || fields.isEmpty();
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"adapter_type\":\"").append(adapterType).append("\",")
          .append("\"is_live\":").append(isLive).append(",")
          .append("\"has_active_screen\":").append(s.hasActiveScreen()).append(",")
          .append("\"screen_class\":").append(s.screenClass() == null ? "null" : "\"" + escape(s.screenClass()) + "\"").append(",")
          .append("\"screen_type\":").append(s.screenType() == null ? "null" : "\"" + escape(s.screenType()) + "\"").append(",")
          .append("\"screen_title\":").append(s.screenTitle() == null ? "null" : "\"" + escape(s.screenTitle()) + "\"").append(",")
          .append("\"screen_width\":").append(s.screenWidth()).append(",")
          .append("\"screen_height\":").append(s.screenHeight()).append(",")
          .append("\"gui_left\":").append(s.guiLeft() == null ? "null" : s.guiLeft()).append(",")
          .append("\"gui_top\":").append(s.guiTop() == null ? "null" : s.guiTop()).append(",")
          .append("\"background_width\":").append(s.backgroundWidth() == null ? "null" : s.backgroundWidth()).append(",")
          .append("\"background_height\":").append(s.backgroundHeight() == null ? "null" : s.backgroundHeight()).append(",")
          .append("\"slot_count\":").append(s.slotCount());

        if (wantAll || fields.contains("slots")) {
            sb.append(",\"slots\":[");
            int writtenSlots = 0;
            for (int i = 0; i < s.slots().size(); i++) {
                GuiSlotSummary slot = s.slots().get(i);
                if (nonEmpty && (slot.item() == null || slot.item().isEmpty())) {
                    continue;
                }
                if (writtenSlots > 0) sb.append(",");
                sb.append("{\"slot_id\":").append(slot.slotId()).append(",\"x\":").append(slot.x()).append(",\"y\":").append(slot.y())
                  .append(",\"item\":").append(serializeItemStack(slot.item(), compact)).append("}");
                writtenSlots++;
            }
            sb.append("]");
        } else {
            sb.append(",\"slots\":[]");
        }

        if (wantAll || fields.contains("widgets")) {
            sb.append(",\"widgets\":[");
            int writtenWidgets = 0;
            for (int i = 0; i < s.widgets().size(); i++) {
                GuiWidgetSummary w = s.widgets().get(i);
                if (compact && !w.visible()) {
                    continue;
                }
                if (writtenWidgets > 0) sb.append(",");
                sb.append("{\"index\":").append(w.index()).append(",\"type\":\"").append(escape(w.type())).append("\",\"text\":\"").append(escape(w.text()))
                  .append("\",\"tooltip\":").append(w.tooltip() == null ? "null" : "\"" + escape(w.tooltip()) + "\"")
                  .append(",\"depth\":").append(w.depth())
                  .append(",\"x\":").append(w.x()).append(",\"y\":").append(w.y()).append(",\"width\":").append(w.width())
                  .append(",\"height\":").append(w.height()).append(",\"active\":").append(w.active()).append(",\"visible\":").append(w.visible()).append("}");
                writtenWidgets++;
            }
            sb.append("]");
        } else {
            sb.append(",\"widgets\":[]");
        }
        sb.append("}");
        String canonical = sb.toString();
        if (tracker != null) {
            long rev = tracker.record("gui", canonical, SimpleJsonParser.parseObjectSafe(canonical));
            if (sinceRev != null && sinceRev == rev) {
                return "{\"unchanged\":true,\"rev\":" + rev + "}";
            }
            return canonical.substring(0, canonical.length() - 1) + ",\"rev\":" + rev + "}";
        }
        return canonical;
    }

    public String serializeTarget(TargetSummary t) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"adapter_type\":\"").append(controller.getAdapterType()).append("\",")
          .append("\"is_live\":").append(controller.isLive()).append(",")
          .append("\"target_type\":\"").append(escape(t.targetType())).append("\",");
        if (t.blockPos() != null) {
            sb.append("\"block_pos\":{\"x\":").append(t.blockPos().x()).append(",\"y\":").append(t.blockPos().y()).append(",\"z\":").append(t.blockPos().z()).append("},");
        } else {
            sb.append("\"block_pos\":null,");
        }
        sb.append("\"block_id\":").append(t.blockId() == null ? "null" : "\"" + escape(t.blockId()) + "\"").append(",")
          .append("\"block_face\":").append(t.blockFace() == null ? "null" : "\"" + escape(t.blockFace()) + "\"").append(",")
          .append("\"entity_uuid\":").append(t.entityUuid() == null ? "null" : "\"" + escape(t.entityUuid()) + "\"").append(",")
          .append("\"entity_type\":").append(t.entityType() == null ? "null" : "\"" + escape(t.entityType()) + "\"").append(",")
          .append("\"entity_name\":").append(t.entityName() == null ? "null" : "\"" + escape(t.entityName()) + "\"").append(",")
          .append("\"distance\":").append(t.distance())
          .append("}");
        return sb.toString();
    }

    public static String serializeItemStack(ItemStackSummary item) {
        return serializeItemStack(item, false);
    }

    public static String serializeItemStack(ItemStackSummary item, boolean compact) {
        if (item == null || item.isEmpty()) {
            return compact
                ? "{\"item_id\":\"minecraft:air\",\"count\":0}"
                : "{\"item_id\":\"minecraft:air\",\"count\":0,\"custom_name\":null,\"lore\":[],\"glint\":false,\"enchantments\":{},\"components_snbt\":null}";
        }
        if (compact) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("item_id", item.itemId());
            m.put("count", item.count());
            if (item.customName() != null) m.put("custom_name", item.customName());
            if (item.glint()) m.put("glint", true);
            if (!item.lore().isEmpty()) m.put("lore", item.lore());
            if (!item.enchantments().isEmpty()) m.put("enchantments", item.enchantments());
            if (item.componentsSnbt() != null) m.put("components_snbt", item.componentsSnbt());
            return SimpleJsonParser.toJson(m);
        }
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"item_id\":\"").append(escape(item.itemId())).append("\",")
          .append("\"count\":").append(item.count()).append(",")
          .append("\"custom_name\":").append(item.customName() == null ? "null" : "\"" + escape(item.customName()) + "\"").append(",")
          .append("\"glint\":").append(item.glint()).append(",")
          .append("\"lore\":[");

        for (int i = 0; i < item.lore().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append("\"").append(escape(item.lore().get(i))).append("\"");
        }
        sb.append("],\"enchantments\":{");
        int eIdx = 0;
        for (Map.Entry<String, Integer> e : item.enchantments().entrySet()) {
            if (eIdx > 0) sb.append(",");
            sb.append("\"").append(escape(e.getKey())).append("\":").append(e.getValue());
            eIdx++;
        }
        sb.append("},\"components_snbt\":")
          .append(item.componentsSnbt() == null ? "null" : "\"" + escape(item.componentsSnbt()) + "\"")
          .append("}");
        return sb.toString();
    }

    private static Map<String, String> parseQuery(String query) {
        Map<String, String> map = new LinkedHashMap<>();
        if (query == null || query.isBlank()) return map;
        for (String param : query.split("&")) {
            int eq = param.indexOf('=');
            if (eq > 0) {
                String k = URLDecoder.decode(param.substring(0, eq), StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                String v = URLDecoder.decode(param.substring(eq + 1), StandardCharsets.UTF_8);
                map.put(k, v);
            }
        }
        return map;
    }

    private static Long parseLongOrNull(String val) {
        if (val == null || val.isBlank()) return null;
        try {
            return Long.parseLong(val.trim());
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static Set<String> parseFields(String fieldsParam) {
        if (fieldsParam == null || fieldsParam.isBlank()) return null;
        Set<String> set = new LinkedHashSet<>();
        for (String f : fieldsParam.split(",")) {
            String trimmed = f.trim().toLowerCase(Locale.ROOT);
            if (!trimmed.isEmpty()) set.add(trimmed);
        }
        return set.isEmpty() ? null : set;
    }

    public static String extractField(String json, String field) {
        return SimpleJsonParser.getString(SimpleJsonParser.parseObjectSafe(json), field);
    }

    public static boolean extractBooleanField(String json, String field, boolean def) {
        return SimpleJsonParser.getBoolean(SimpleJsonParser.parseObjectSafe(json), field, def);
    }

    public static float extractFloatField(String json, String field, float def) {
        return SimpleJsonParser.getFloat(SimpleJsonParser.parseObjectSafe(json), field, def);
    }

    public static int extractIntField(String json, String field, int def) {
        return SimpleJsonParser.getInt(SimpleJsonParser.parseObjectSafe(json), field, def);
    }

    public static List<String> extractStringList(String json, String field) {
        return SimpleJsonParser.getStringList(SimpleJsonParser.parseObjectSafe(json), field);
    }

    public static Map<String, String> extractStringMap(String json, String field) {
        return SimpleJsonParser.getStringMap(SimpleJsonParser.parseObjectSafe(json), field);
    }

    private static String escape(String s) {
        return SimpleJsonParser.escape(s);
    }
}
