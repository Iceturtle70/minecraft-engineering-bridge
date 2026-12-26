package net.engineeringbridge.adapter.live;

import net.engineeringbridge.compat.ExternalAccessoriesCompat;
import net.engineeringbridge.gameplay.*;
import net.engineeringbridge.mixin.HandledScreenAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.narration.Narration;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;

import java.lang.reflect.Field;
import java.util.*;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Live Minecraft GUI inspection, recursive widget extraction, coordinate mouse control, and semantic selector actions.
 */
public final class LiveGuiDriver {
    private static final Logger LOGGER = Logger.getLogger("LiveGuiDriver");

    private record WidgetNode(ClickableWidget widget, int depth) {}

    public static String resolveScreenType(Screen screen) {
        if (screen == null) {
            return null;
        }
        if (screen instanceof InventoryScreen) {
            return "minecraft:player_inventory";
        }
        if (screen instanceof CreativeInventoryScreen) {
            return "minecraft:creative_inventory";
        }
        if (screen instanceof TitleScreen) {
            return "minecraft:title_screen";
        }
        if (screen instanceof HandledScreen<?> hs) {
            ScreenHandler handler = hs.getScreenHandler();
            if (handler != null) {
                try {
                    ScreenHandlerType<?> type = handler.getType();
                    if (type != null) {
                        var id = Registries.SCREEN_HANDLER.getId(type);
                        if (id != null) {
                            return id.toString();
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }
        return screen.getClass().getSimpleName();
    }

    public GuiStateSummary getGuiState() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.currentScreen == null) {
            return GuiStateSummary.none();
        }
        try {
            return LiveThreadExecutor.runOnClientSync(client, () -> {
                Screen screen = client.currentScreen;
                if (screen == null) {
                    return GuiStateSummary.none();
                }

                String screenClass = screen.getClass().getSimpleName();
                String screenType = resolveScreenType(screen);
                String title = screen.getTitle() != null ? screen.getTitle().getString() : "";
                RegistryWrapper.WrapperLookup lookup = client.world != null ? client.world.getRegistryManager() : null;

                List<GuiSlotSummary> slotList = new ArrayList<>();
                if (client.player != null && client.player.currentScreenHandler != null) {
                    for (Slot s : client.player.currentScreenHandler.slots) {
                        slotList.add(new GuiSlotSummary(
                            s.id,
                            s.x,
                            s.y,
                            ExternalAccessoriesCompat.convertStack(s.getStack(), lookup)
                        ));
                    }
                }

                List<WidgetNode> collected = new ArrayList<>();
                Set<Element> visited = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Element elem : screen.children()) {
                    collectWidgets(elem, 0, visited, collected);
                }

                List<GuiWidgetSummary> widgetList = new ArrayList<>(collected.size());
                for (int i = 0; i < collected.size(); i++) {
                    WidgetNode node = collected.get(i);
                    ClickableWidget cw = node.widget();
                    String text = cw.getMessage() != null ? cw.getMessage().getString() : "";
                    String tooltip = extractWidgetTooltip(cw, client, text);
                    widgetList.add(new GuiWidgetSummary(
                        i,
                        cw.getClass().getSimpleName(),
                        text,
                        cw.getX(),
                        cw.getY(),
                        cw.getWidth(),
                        cw.getHeight(),
                        cw.active,
                        cw.visible,
                        tooltip,
                        node.depth()
                    ));
                }

                Integer guiLeft = null;
                Integer guiTop = null;
                Integer backgroundWidth = null;
                Integer backgroundHeight = null;
                if (screen instanceof HandledScreen<?> hs) {
                    HandledScreenAccessor acc = (HandledScreenAccessor) hs;
                    guiLeft = acc.bridge$getGuiLeft();
                    guiTop = acc.bridge$getGuiTop();
                    backgroundWidth = acc.bridge$getBackgroundWidth();
                    backgroundHeight = acc.bridge$getBackgroundHeight();
                }

                return new GuiStateSummary(
                    true,
                    screenClass,
                    title,
                    slotList.size(),
                    slotList,
                    widgetList,
                    screen.width,
                    screen.height,
                    guiLeft,
                    guiTop,
                    backgroundWidth,
                    backgroundHeight,
                    screenType
                );
            }, 3);
        } catch (Exception e) {
            LOGGER.warning("[Gameplay] Failed to inspect GUI state: " + e.getMessage());
            return GuiStateSummary.none();
        }
    }

    public GameplayActionResult openInventoryScreen() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("GUI_OPEN", "Player not in game");
        }
        client.execute(() -> client.setScreen(new InventoryScreen(client.player)));
        return GameplayActionResult.ok("GUI_OPEN", "Opened InventoryScreen.");
    }

    public GameplayActionResult closeActiveScreen() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return GameplayActionResult.failed("GUI_CLOSE", "MinecraftClient not available");
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.closeHandledScreen();
            }
            client.setScreen(null);
        });
        return GameplayActionResult.ok("GUI_CLOSE", "Closed active screen.");
    }

    public GameplayActionResult clickGuiSlot(int slotId, int button, String actionType) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.interactionManager == null) {
            return GameplayActionResult.failed("GUI_SLOT", "Client or player not ready");
        }
        SlotActionType act;
        try {
            act = SlotActionType.valueOf(actionType != null ? actionType.toUpperCase() : "PICKUP");
        } catch (IllegalArgumentException e) {
            act = SlotActionType.PICKUP;
        }
        final SlotActionType finalAct = act;
        client.execute(() -> {
            if (client.player.currentScreenHandler != null) {
                int syncId = client.player.currentScreenHandler.syncId;
                client.interactionManager.clickSlot(syncId, slotId, button, finalAct, client.player);
            }
        });
        return GameplayActionResult.ok("GUI_SLOT", "Executed slot click slot=" + slotId + " button=" + button + " action=" + act);
    }

    public GameplayActionResult clickGuiButton(int widgetIndex, String widgetLabel) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.currentScreen == null) {
            return GameplayActionResult.failed("GUI_BUTTON", "No active GUI screen open");
        }
        try {
            return LiveThreadExecutor.runOnClientSync(client, () -> {
                Screen screen = client.currentScreen;
                if (screen == null) {
                    return GameplayActionResult.failed("GUI_BUTTON", "No active GUI screen open");
                }
                List<WidgetNode> collected = new ArrayList<>();
                Set<Element> visited = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Element elem : screen.children()) {
                    collectWidgets(elem, 0, visited, collected);
                }
                for (int idx = 0; idx < collected.size(); idx++) {
                    ClickableWidget cw = collected.get(idx).widget();
                    String text = cw.getMessage() != null ? cw.getMessage().getString() : "";
                    String tooltip = extractWidgetTooltip(cw, client, text);
                    boolean matchesLabel = widgetLabel != null && !widgetLabel.isBlank()
                        && (text.equalsIgnoreCase(widgetLabel)
                            || (tooltip != null && tooltip.toLowerCase(Locale.ROOT).contains(widgetLabel.toLowerCase(Locale.ROOT))));
                    if (idx == widgetIndex || matchesLabel) {
                        cw.playDownSound(client.getSoundManager());
                        cw.onClick(cw.getX() + cw.getWidth() / 2.0, cw.getY() + cw.getHeight() / 2.0);
                        return GameplayActionResult.ok("GUI_BUTTON", "Clicked widget index=" + idx + " label=" + widgetLabel);
                    }
                }
                return GameplayActionResult.failed("GUI_BUTTON", "Widget not found (index=" + widgetIndex + ", label=" + widgetLabel + ")");
            }, 3);
        } catch (Exception e) {
            return GameplayActionResult.failed("GUI_BUTTON", "Failed to click GUI button: " + e.getMessage());
        }
    }

    public GameplayActionResult writeGuiText(String text) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.currentScreen == null) {
            return GameplayActionResult.failed("GUI_TEXT", "No active GUI screen open");
        }
        client.execute(() -> {
            if (client.currentScreen != null && text != null) {
                List<TextFieldWidget> fields = new ArrayList<>();
                Set<Element> visited = Collections.newSetFromMap(new IdentityHashMap<>());
                for (Element elem : client.currentScreen.children()) {
                    collectTextFields(elem, 0, visited, fields);
                }
                for (TextFieldWidget tf : fields) {
                    if (tf.isFocused()) {
                        tf.write(text);
                        return;
                    }
                }
                if (!fields.isEmpty()) {
                    fields.get(0).write(text);
                }
            }
        });
        return GameplayActionResult.ok("GUI_TEXT", "Entered text into active GUI: " + text);
    }

    public GameplayActionResult guiMouseInteract(
        double x,
        double y,
        int button,
        String action,
        double scrollDelta,
        double horizontalDelta,
        boolean shift,
        boolean ctrl
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.currentScreen == null) {
            return GameplayActionResult.failed("GUI_MOUSE", "No active GUI screen open");
        }
        String act = (action != null && !action.isBlank()) ? action.trim().toUpperCase(Locale.ROOT) : "CLICK";
        try {
            return LiveThreadExecutor.runOnClientSync(client, () -> {
                Screen screen = client.currentScreen;
                if (screen == null) {
                    return GameplayActionResult.failed("GUI_MOUSE", "No active GUI screen open");
                }
                String beforeScreen = screen.getClass().getSimpleName();
                BridgeGuiModifierState.set(shift, ctrl);
                boolean handled = false;
                try {
                    switch (act) {
                        case "CLICK" -> {
                            screen.mouseMoved(x, y);
                            boolean clicked = screen.mouseClicked(x, y, button);
                            boolean released = false;
                            if (client.currentScreen == screen) {
                                released = screen.mouseReleased(x, y, button);
                            }
                            handled = clicked || released;
                        }
                        case "PRESS" -> {
                            screen.mouseMoved(x, y);
                            handled = screen.mouseClicked(x, y, button);
                        }
                        case "RELEASE" -> handled = screen.mouseReleased(x, y, button);
                        case "SCROLL" -> {
                            screen.mouseMoved(x, y);
                            handled = screen.mouseScrolled(x, y, horizontalDelta, scrollDelta);
                        }
                        case "MOVE" -> {
                            screen.mouseMoved(x, y);
                            handled = true;
                        }
                        default -> {
                            return GameplayActionResult.failed("GUI_MOUSE", "Unsupported gui/mouse action: " + act);
                        }
                    }
                } finally {
                    BridgeGuiModifierState.clear();
                }

                String afterScreen = client.currentScreen != null ? client.currentScreen.getClass().getSimpleName() : "";
                Map<String, Object> details = new LinkedHashMap<>();
                details.put("handled", handled);
                details.put("action", act);
                details.put("button", button);
                details.put("x", x);
                details.put("y", y);
                details.put("shift", shift);
                details.put("ctrl", ctrl);
                details.put("screen_before", beforeScreen);
                details.put("screen_after", afterScreen);

                return GameplayActionResult.ok(
                    "GUI_MOUSE",
                    "Executed GUI mouse " + act + " at (" + x + ", " + y + ") button=" + button + " handled=" + handled,
                    details
                );
            }, 5);
        } catch (Exception e) {
            return GameplayActionResult.failed("GUI_MOUSE", "GUI mouse interaction failed: " + e.getMessage());
        }
    }

    public GuiActResult guiAct(
        String selector,
        int button,
        String action,
        double scrollDelta,
        double horizontalDelta,
        boolean shift,
        boolean ctrl,
        int waitTicks
    ) {
        if (selector == null || selector.isBlank()) {
            return GuiActResult.failed(selector, "Selector cannot be empty.");
        }
        GuiStateSummary before = getGuiState();
        if (!before.hasActiveScreen()) {
            return GuiActResult.failed(selector, "No active GUI screen open.");
        }

        String sel = selector.trim();
        String lower = sel.toLowerCase(Locale.ROOT);
        String matchedKind = null;
        double targetX = 0.0;
        double targetY = 0.0;
        Integer matchedWidgetIndex = null;
        String tooltipBefore = null;

        if (lower.startsWith("tooltip~=") || lower.startsWith("text~=") || lower.startsWith("widget:index=")) {
            GuiWidgetSummary matchedWidget = null;
            if (lower.startsWith("tooltip~=")) {
                String needle = sel.substring("tooltip~=".length()).trim().toLowerCase(Locale.ROOT);
                for (GuiWidgetSummary w : before.widgets()) {
                    if (w.visible() && w.tooltip() != null && w.tooltip().toLowerCase(Locale.ROOT).contains(needle)) {
                        matchedWidget = w;
                        break;
                    }
                }
            } else if (lower.startsWith("text~=")) {
                String needle = sel.substring("text~=".length()).trim().toLowerCase(Locale.ROOT);
                for (GuiWidgetSummary w : before.widgets()) {
                    if (w.visible() && w.text() != null && w.text().toLowerCase(Locale.ROOT).contains(needle)) {
                        matchedWidget = w;
                        break;
                    }
                }
            } else {
                int idx = Integer.parseInt(sel.substring("widget:index=".length()).trim());
                for (GuiWidgetSummary w : before.widgets()) {
                    if (w.index() == idx) {
                        matchedWidget = w;
                        break;
                    }
                }
            }
            if (matchedWidget == null) {
                return GuiActResult.failed(selector, "No matching widget found for selector: " + selector);
            }
            matchedKind = "widget";
            matchedWidgetIndex = matchedWidget.index();
            tooltipBefore = matchedWidget.tooltip();
            targetX = matchedWidget.x() + matchedWidget.width() / 2.0;
            targetY = matchedWidget.y() + matchedWidget.height() / 2.0;
        } else if (lower.startsWith("slot:item=") || lower.startsWith("slot:")) {
            if (before.guiLeft() == null || before.guiTop() == null) {
                return GuiActResult.failed(selector, "Active screen does not expose HandledScreen slot origin (gui_left/gui_top).");
            }
            GuiSlotSummary matchedSlot = null;
            if (lower.startsWith("slot:item=")) {
                String needle = sel.substring("slot:item=".length()).trim().toLowerCase(Locale.ROOT);
                for (GuiSlotSummary s : before.slots()) {
                    if (s.item() != null && !s.item().isEmpty() && s.item().itemId().toLowerCase(Locale.ROOT).contains(needle)) {
                        matchedSlot = s;
                        break;
                    }
                }
            } else {
                int targetSlotId = Integer.parseInt(sel.substring("slot:".length()).trim());
                for (GuiSlotSummary s : before.slots()) {
                    if (s.slotId() == targetSlotId) {
                        matchedSlot = s;
                        break;
                    }
                }
            }
            if (matchedSlot == null) {
                return GuiActResult.failed(selector, "No matching slot found for selector: " + selector);
            }
            matchedKind = "slot";
            targetX = before.guiLeft() + matchedSlot.x() + 8.0;
            targetY = before.guiTop() + matchedSlot.y() + 8.0;
        } else if (lower.startsWith("xy:")) {
            String[] coords = sel.substring(3).split(",", 2);
            if (coords.length != 2) {
                return GuiActResult.failed(selector, "Expected xy:X,Y selector format");
            }
            matchedKind = "xy";
            targetX = Double.parseDouble(coords[0].trim());
            targetY = Double.parseDouble(coords[1].trim());
        } else {
            return GuiActResult.failed(selector, "Unsupported selector syntax: " + selector);
        }

        GameplayActionResult mouseRes = guiMouseInteract(
            targetX, targetY, button, action, scrollDelta, horizontalDelta, shift, ctrl
        );
        if (!mouseRes.success()) {
            return GuiActResult.failed(selector, mouseRes.error());
        }

        int clampedWait = Math.max(0, Math.min(waitTicks, 20));
        if (clampedWait > 0) {
            try {
                Thread.sleep(clampedWait * 50L);
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
            }
        }

        GuiStateSummary after = getGuiState();
        String tooltipAfter = null;
        if (matchedWidgetIndex != null && after.hasActiveScreen()) {
            for (GuiWidgetSummary w : after.widgets()) {
                if (w.index() == matchedWidgetIndex) {
                    tooltipAfter = w.tooltip();
                    break;
                }
            }
        }
        List<Map<String, Object>> deltas = computeSlotDeltas(before.slots(), after.slots());
        boolean handled = false;
        if (mouseRes.details() instanceof Map<?, ?> m && m.get("handled") instanceof Boolean b) {
            handled = b;
        }

        return new GuiActResult(
            true,
            selector,
            matchedKind,
            targetX,
            targetY,
            handled,
            before.screenClass(),
            after.hasActiveScreen() ? after.screenClass() : null,
            after.hasActiveScreen() ? after.screenType() : null,
            tooltipBefore,
            tooltipAfter,
            deltas,
            null
        );
    }

    private static List<Map<String, Object>> computeSlotDeltas(List<GuiSlotSummary> before, List<GuiSlotSummary> after) {
        Map<Integer, GuiSlotSummary> bMap = new LinkedHashMap<>();
        for (GuiSlotSummary s : before) {
            bMap.put(s.slotId(), s);
        }
        Map<Integer, GuiSlotSummary> aMap = new LinkedHashMap<>();
        for (GuiSlotSummary s : after) {
            aMap.put(s.slotId(), s);
        }
        Set<Integer> allIds = new LinkedHashSet<>(bMap.keySet());
        allIds.addAll(aMap.keySet());
        List<Map<String, Object>> deltas = new ArrayList<>();
        for (Integer id : allIds) {
            GuiSlotSummary bs = bMap.get(id);
            GuiSlotSummary as = aMap.get(id);
            String bi = (bs != null && bs.item() != null) ? bs.item().itemId() : "minecraft:air";
            int bc = (bs != null && bs.item() != null) ? bs.item().count() : 0;
            String ai = (as != null && as.item() != null) ? as.item().itemId() : "minecraft:air";
            int ac = (as != null && as.item() != null) ? as.item().count() : 0;
            if (!bi.equals(ai) || bc != ac) {
                Map<String, Object> d = new LinkedHashMap<>();
                d.put("slot_id", id);
                d.put("before_item", bi);
                d.put("before_count", bc);
                d.put("after_item", ai);
                d.put("after_count", ac);
                deltas.add(d);
            }
        }
        return deltas;
    }

    private static void collectWidgets(Element elem, int depth, Set<Element> visited, List<WidgetNode> out) {
        if (elem == null || depth > 16 || !visited.add(elem)) {
            return;
        }
        if (elem instanceof ClickableWidget cw) {
            out.add(new WidgetNode(cw, depth));
        }
        if (elem instanceof ParentElement pe) {
            List<? extends Element> children = pe.children();
            if (children != null) {
                for (Element child : children) {
                    collectWidgets(child, depth + 1, visited, out);
                }
            }
        }
    }

    private static void collectTextFields(Element elem, int depth, Set<Element> visited, List<TextFieldWidget> out) {
        if (elem == null || depth > 16 || !visited.add(elem)) {
            return;
        }
        if (elem instanceof TextFieldWidget tf) {
            out.add(tf);
        }
        if (elem instanceof ParentElement pe) {
            List<? extends Element> children = pe.children();
            if (children != null) {
                for (Element child : children) {
                    collectTextFields(child, depth + 1, visited, out);
                }
            }
        }
    }

    private static String extractWidgetTooltip(ClickableWidget cw, MinecraftClient client, String widgetText) {
        if (cw == null) {
            return null;
        }
        try {
            Tooltip tt = cw.getTooltip();
            if (tt != null) {
                List<OrderedText> lines = tt.getLines(client);
                if (lines != null && !lines.isEmpty()) {
                    List<String> rendered = new ArrayList<>(lines.size());
                    for (OrderedText ot : lines) {
                        StringBuilder lineSb = new StringBuilder();
                        ot.accept((index, style, codePoint) -> {
                            lineSb.appendCodePoint(codePoint);
                            return true;
                        });
                        String lineStr = lineSb.toString().trim();
                        if (!lineStr.isEmpty()) {
                            rendered.add(lineStr);
                        }
                    }
                    if (!rendered.isEmpty()) {
                        return String.join("\n", rendered);
                    }
                }
            }
        } catch (Throwable ignored) {}

        Class<?> cls = cw.getClass();
        while (cls != null && cls != Object.class && !cls.getName().startsWith("net.minecraft.")) {
            for (Field f : cls.getDeclaredFields()) {
                if (f.getName().toLowerCase(Locale.ROOT).contains("tooltip")) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(cw);
                        String extracted = convertTooltipObject(val, client);
                        if (extracted != null && !extracted.isBlank()) {
                            return extracted;
                        }
                    } catch (Throwable ignored) {}
                }
            }
            cls = cls.getSuperclass();
        }

        if (widgetText == null || widgetText.isBlank()) {
            try {
                List<String> narrated = new ArrayList<>();
                NarrationMessageBuilder builder = new NarrationMessageBuilder() {
                    @Override
                    public void put(NarrationPart part, Narration<?> narration) {
                        if ((part == NarrationPart.TITLE || part == NarrationPart.HINT) && narration != null) {
                            narration.forEachSentence(s -> {
                                if (s != null && !s.isBlank()) {
                                    narrated.add(s.trim());
                                }
                            });
                        }
                    }

                    @Override
                    public NarrationMessageBuilder nextMessage() {
                        return this;
                    }
                };
                cw.appendNarrations(builder);
                if (!narrated.isEmpty()) {
                    return String.join("\n", narrated);
                }
            } catch (Throwable ignored) {}
        }

        return null;
    }

    private static String convertTooltipObject(Object val, MinecraftClient client) {
        if (val == null) return null;
        if (val instanceof Optional<?> opt) {
            val = opt.orElse(null);
            if (val == null) return null;
        }
        if (val instanceof Supplier<?> sup) {
            try {
                val = sup.get();
            } catch (Throwable ignored) {
                return null;
            }
            if (val == null) return null;
        }
        if (val instanceof Tooltip tt) {
            List<OrderedText> lines = tt.getLines(client);
            if (lines != null && !lines.isEmpty()) {
                List<String> out = new ArrayList<>();
                for (OrderedText ot : lines) {
                    StringBuilder sb = new StringBuilder();
                    ot.accept((idx, style, cp) -> {
                        sb.appendCodePoint(cp);
                        return true;
                    });
                    if (!sb.isEmpty()) out.add(sb.toString().trim());
                }
                return out.isEmpty() ? null : String.join("\n", out);
            }
            return null;
        }
        if (val instanceof Text t) {
            String s = t.getString();
            return (s != null && !s.isBlank()) ? s : null;
        }
        if (val instanceof String s) {
            return !s.isBlank() ? s : null;
        }
        if (val instanceof Collection<?> col) {
            List<String> lines = new ArrayList<>();
            for (Object item : col) {
                String converted = convertTooltipObject(item, client);
                if (converted != null && !converted.isBlank()) {
                    lines.add(converted);
                }
            }
            return lines.isEmpty() ? null : String.join("\n", lines);
        }
        return null;
    }
}
