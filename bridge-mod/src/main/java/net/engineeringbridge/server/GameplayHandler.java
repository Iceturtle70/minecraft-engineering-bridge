package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import net.engineeringbridge.gameplay.*;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class GameplayHandler implements HttpHandler {
    private final GameplayController controller;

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
        } catch (Exception e) {
            sendResponse(exchange, 500, "{\"success\":false,\"error\":\"Internal error: " + escape(e.getMessage()) + "\"}");
        }
    }

    private void handleState(HttpExchange exchange) throws IOException {
        PlayerStateSummary state = controller.getPlayerState();
        sendResponse(exchange, 200, serializePlayerState(state));
    }

    private void handleInventory(HttpExchange exchange) throws IOException {
        PlayerStateSummary state = controller.getPlayerState();
        sendResponse(exchange, 200, serializeInventory(state.inventory()));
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
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        String action = extractField(body, "action");
        String hand = extractField(body, "hand");
        int durationMs = extractIntField(body, "duration_ms", 100);

        GameplayActionResult res = controller.performPlayerAction(action, hand, durationMs, allowMutations);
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
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        String itemId = extractField(body, "item_id");
        int count = extractIntField(body, "count", 1);
        String customName = extractField(body, "custom_name");
        List<String> lore = extractStringList(body, "lore");
        Map<String, String> customData = extractStringMap(body, "custom_data");

        GameplayActionResult res = controller.giveItem(itemId, count, customName, lore, customData, allowMutations);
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
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        String command = extractField(body, "command");

        GameplayActionResult res = controller.executeCommand(command, allowMutations);
        sendActionResult(exchange, res);
    }

    private void handleScreenshot(HttpExchange exchange) throws IOException {
        String body = readBody(exchange);
        String prefix = extractField(body, "filename_prefix");

        ScreenshotSummary shot = controller.captureScreenshot(prefix);
        if (shot.success()) {
            String json = String.format(
                "{\"status\":\"OK\",\"success\":true,\"filename\":\"%s\",\"path\":\"%s\",\"width\":%d,\"height\":%d,\"timestamp\":%d}",
                escape(shot.filename()), escape(shot.path()), shot.width(), shot.height(), shot.timestamp()
            );
            sendResponse(exchange, 200, json);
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
        GuiStateSummary state = controller.getGuiState();
        sendResponse(exchange, 200, serializeGuiState(state));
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
        boolean allowMutations = extractBooleanField(body, "allow_mutations", false);
        String text = extractField(body, "text");

        GameplayActionResult res = controller.writeGuiText(text, allowMutations);
        sendActionResult(exchange, res);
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
        if (res.success()) {
            sendResponse(exchange, 200, "{\"status\":\"OK\",\"success\":true,\"action\":\"" + escape(res.action()) + "\",\"message\":\"" + escape(res.message()) + "\",\"adapter_type\":\"" + adapter + "\",\"is_live\":" + isLive + "}");
        } else {
            sendResponse(exchange, 400, "{\"status\":\"FAILED\",\"success\":false,\"action\":\"" + escape(res.action()) + "\",\"error\":\"" + escape(res.error()) + "\",\"adapter_type\":\"" + adapter + "\",\"is_live\":" + isLive + "}");
        }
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
        String adapter = controller.getAdapterType();
        boolean isLive = controller.isLive();
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"adapter_type\":\"").append(adapter).append("\",")
          .append("\"is_live\":").append(isLive).append(",")
          .append("\"in_game\":").append(s.inGame()).append(",");

        if (!s.inGame()) {
            sb.append("\"player\":null,\"world\":null}");
            return sb.toString();
        }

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
          .append("\"inventory\":").append(serializeInventory(s.inventory()))
          .append("},")
          .append("\"world\":{")
            .append("\"name\":").append(s.worldName() == null ? "null" : "\"" + escape(s.worldName()) + "\"").append(",")
            .append("\"dimension\":").append(s.dimension() == null ? "null" : "\"" + escape(s.dimension()) + "\"").append(",")
            .append("\"is_paused\":").append(s.isPaused()).append(",")
            .append("\"current_screen\":").append(s.currentScreen() == null ? "null" : "\"" + escape(s.currentScreen()) + "\"")
          .append("}}");

        return sb.toString();
    }

    public static String serializeInventory(InventorySummary inv) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"selected_slot\":").append(inv.selectedSlot()).append(",")
          .append("\"main_hand\":").append(serializeItemStack(inv.mainHand())).append(",")
          .append("\"off_hand\":").append(serializeItemStack(inv.offHand())).append(",")
          .append("\"armor\":{")
            .append("\"head\":").append(serializeItemStack(inv.armor().get("head"))).append(",")
            .append("\"chest\":").append(serializeItemStack(inv.armor().get("chest"))).append(",")
            .append("\"legs\":").append(serializeItemStack(inv.armor().get("legs"))).append(",")
            .append("\"feet\":").append(serializeItemStack(inv.armor().get("feet")))
          .append("},")
          .append("\"accessories\":[");

        for (int i = 0; i < inv.accessories().size(); i++) {
            if (i > 0) sb.append(",");
            AccessorySlotSummary acc = inv.accessories().get(i);
            sb.append("{\"provider\":\"").append(escape(acc.provider())).append("\",\"slot_name\":\"").append(escape(acc.slotName()))
              .append("\",\"index\":").append(acc.index()).append(",\"item\":").append(serializeItemStack(acc.item())).append("}");
        }
        sb.append("],")
          .append("\"main_inventory\":[");

        for (int i = 0; i < inv.mainInventory().size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(serializeItemStack(inv.mainInventory().get(i)));
        }
        sb.append("]}");
        return sb.toString();
    }

    public String serializeGuiState(GuiStateSummary s) {
        StringBuilder sb = new StringBuilder();
        sb.append("{")
          .append("\"adapter_type\":\"").append(controller.getAdapterType()).append("\",")
          .append("\"is_live\":").append(controller.isLive()).append(",")
          .append("\"has_active_screen\":").append(s.hasActiveScreen()).append(",")
          .append("\"screen_class\":").append(s.screenClass() == null ? "null" : "\"" + escape(s.screenClass()) + "\"").append(",")
          .append("\"screen_title\":").append(s.screenTitle() == null ? "null" : "\"" + escape(s.screenTitle()) + "\"").append(",")
          .append("\"slot_count\":").append(s.slotCount()).append(",")
          .append("\"slots\":[");

        for (int i = 0; i < s.slots().size(); i++) {
            if (i > 0) sb.append(",");
            GuiSlotSummary slot = s.slots().get(i);
            sb.append("{\"slot_id\":").append(slot.slotId()).append(",\"x\":").append(slot.x()).append(",\"y\":").append(slot.y())
              .append(",\"item\":").append(serializeItemStack(slot.item())).append("}");
        }
        sb.append("],\"widgets\":[");
        for (int i = 0; i < s.widgets().size(); i++) {
            if (i > 0) sb.append(",");
            GuiWidgetSummary w = s.widgets().get(i);
            sb.append("{\"index\":").append(w.index()).append(",\"type\":\"").append(escape(w.type())).append("\",\"text\":\"").append(escape(w.text()))
              .append("\",\"x\":").append(w.x()).append(",\"y\":").append(w.y()).append(",\"width\":").append(w.width())
              .append(",\"height\":").append(w.height()).append(",\"active\":").append(w.active()).append(",\"visible\":").append(w.visible()).append("}");
        }
        sb.append("]}");
        return sb.toString();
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
        if (item == null || item.isEmpty()) {
            return "{\"item_id\":\"minecraft:air\",\"count\":0,\"custom_name\":null,\"lore\":[],\"glint\":false,\"enchantments\":{}}";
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
        sb.append("}}");
        return sb.toString();
    }

    public static String extractField(String json, String field) {
        if (json == null) return null;
        String pattern = "\"" + field + "\":";
        int idx = json.indexOf(pattern);
        if (idx == -1) {
            pattern = "\"" + field + "\" :";
            idx = json.indexOf(pattern);
            if (idx == -1) return null;
        }

        int start = idx + pattern.length();
        while (start < json.length() && (json.charAt(start) == ' ' || json.charAt(start) == '\t')) {
            start++;
        }
        if (start >= json.length()) return null;

        if (json.charAt(start) == '"') {
            int end = json.indexOf('"', start + 1);
            if (end != -1) {
                return json.substring(start + 1, end);
            }
        } else {
            int end = start;
            while (end < json.length() && json.charAt(end) != ',' && json.charAt(end) != '}' && json.charAt(end) != '\n' && json.charAt(end) != '\r') {
                end++;
            }
            String val = json.substring(start, end).trim();
            if ("null".equalsIgnoreCase(val)) return null;
            return val;
        }
        return null;
    }

    public static boolean extractBooleanField(String json, String field, boolean def) {
        String val = extractField(json, field);
        if (val == null) return def;
        return Boolean.parseBoolean(val);
    }

    public static float extractFloatField(String json, String field, float def) {
        String val = extractField(json, field);
        if (val == null) return def;
        try {
            return Float.parseFloat(val);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static int extractIntField(String json, String field, int def) {
        String val = extractField(json, field);
        if (val == null) return def;
        try {
            return Integer.parseInt(val);
        } catch (NumberFormatException e) {
            return def;
        }
    }

    public static List<String> extractStringList(String json, String field) {
        List<String> list = new ArrayList<>();
        if (json == null) return list;
        String pattern = "\"" + field + "\":";
        int idx = json.indexOf(pattern);
        if (idx == -1) {
            pattern = "\"" + field + "\" :";
            idx = json.indexOf(pattern);
            if (idx == -1) return list;
        }
        int arrStart = json.indexOf('[', idx + pattern.length());
        if (arrStart == -1) return list;
        int arrEnd = json.indexOf(']', arrStart + 1);
        if (arrEnd == -1) return list;
        String content = json.substring(arrStart + 1, arrEnd).trim();
        if (content.isEmpty()) return list;

        int curr = 0;
        while (curr < content.length()) {
            int q1 = content.indexOf('"', curr);
            if (q1 == -1) break;
            int q2 = content.indexOf('"', q1 + 1);
            if (q2 == -1) break;
            list.add(content.substring(q1 + 1, q2));
            curr = q2 + 1;
        }
        return list;
    }

    public static Map<String, String> extractStringMap(String json, String field) {
        Map<String, String> map = new LinkedHashMap<>();
        if (json == null) return map;
        String pattern = "\"" + field + "\":";
        int idx = json.indexOf(pattern);
        if (idx == -1) {
            pattern = "\"" + field + "\" :";
            idx = json.indexOf(pattern);
            if (idx == -1) return map;
        }
        int objStart = json.indexOf('{', idx + pattern.length());
        if (objStart == -1) return map;
        int objEnd = json.indexOf('}', objStart + 1);
        if (objEnd == -1) return map;
        String content = json.substring(objStart + 1, objEnd).trim();
        if (content.isEmpty()) return map;

        String[] pairs = content.split(",");
        for (String pair : pairs) {
            String[] kv = pair.split(":", 2);
            if (kv.length == 2) {
                String k = kv[0].trim().replace("\"", "");
                String v = kv[1].trim().replace("\"", "");
                if (!k.isEmpty()) {
                    map.put(k, v);
                }
            }
        }
        return map;
    }

    private static String escape(String s) {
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
