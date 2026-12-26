package net.engineeringbridge.gameplay;

import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;

import java.util.Locale;
import java.util.logging.Logger;

public class GameplayController {
    private static final Logger LOGGER = Logger.getLogger("GameplayController");
    private final MinecraftAdapter adapter;

    public GameplayController() {
        this(MinecraftAdapterFactory.getAdapter());
    }

    public GameplayController(MinecraftAdapter adapter) {
        this.adapter = adapter;
    }

    public boolean isWorldProtected(String worldName) {
        if (worldName == null || worldName.isBlank()) {
            return true;
        }

        if ("true".equalsIgnoreCase(System.getProperty("bridge.allow.all.worlds")) ||
            "true".equalsIgnoreCase(System.getenv("BRIDGE_ALLOW_ALL_WORLDS"))) {
            return false;
        }

        String lower = worldName.toLowerCase(Locale.ROOT);

        // Support only the dedicated worlds used by the test suites.
        if (!java.util.Set.of(
            "engineering_autonomous_test_world",
            "benchmark_test_world",
            "flat_stress_testing"
        ).contains(lower)) {
            return true;
        }

        // Resolve canonical paths if FabricLoader is active
        try {
            Class<?> flClass = Class.forName("net.fabricmc.loader.api.FabricLoader");
            Object flInstance = flClass.getMethod("getInstance").invoke(null);
            if (flInstance != null) {
                java.nio.file.Path gameDir = (java.nio.file.Path) flClass.getMethod("getGameDir").invoke(flInstance);
                if (gameDir != null) {
                    java.nio.file.Path canonicalGameDir = gameDir.toRealPath();
                    String gamePath = canonicalGameDir.toString().toLowerCase(Locale.ROOT);

                    boolean isTestInstance = gamePath.contains("1.21.1-engineering-test");
                    boolean isPrimaryInstance = (gamePath.contains("instances\\1.21.1")
                        || gamePath.contains("instances/1.21.1")) && !isTestInstance;

                    if (isPrimaryInstance) {
                        boolean isExplicitTest = lower.equals("engineering_autonomous_test_world")
                            || lower.equals("benchmark_test_world")
                            || lower.equals("flat_stress_testing");
                        if (!isExplicitTest) {
                            LOGGER.warning("[Security] Denying mutation in productive instance save: " + worldName);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}

        return false;
    }

    public void validateMutationPermission(boolean allowMutations) {
        if (!allowMutations) {
            throw new SecurityException("Mutation rejected: 'allow_mutations': true is required in test mode.");
        }
        String currentWorld = adapter.getWorldName();
        if (isWorldProtected(currentWorld)) {
            throw new SecurityException("Mutation rejected: World '" + currentWorld + "' is protected against automated gameplay mutations. Switch to an isolated test world.");
        }
    }

    public String getAdapterType() {
        return adapter.getAdapterType();
    }

    public boolean isLive() {
        return adapter.isLive();
    }

    public PlayerStateSummary getPlayerState() {
        return adapter.getPlayerState();
    }

    public GameplayActionResult setPlayerLook(float yaw, float pitch, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.setPlayerLook(yaw, pitch);
    }

    public GameplayActionResult applyPlayerInput(float forward, float sideways, boolean jump, boolean sneak, boolean sprint, int durationMs, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.applyPlayerInput(forward, sideways, jump, sneak, sprint, durationMs);
    }

    public GameplayActionResult performPlayerAction(String action, String hand, int durationMs, boolean allowMutations) {
        return performPlayerAction(action, hand, durationMs, false, allowMutations);
    }

    public GameplayActionResult performPlayerAction(String action, String hand, int durationMs, boolean sneak, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.performPlayerAction(action, hand, durationMs, sneak);
    }

    public GameplayActionResult equipItem(int sourceSlot, String destination, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.equipItem(sourceSlot, destination);
    }

    public GameplayActionResult giveItem(String itemId, int count, String customName, boolean allowMutations) {
        return giveItem(itemId, count, customName, java.util.Collections.emptyList(), java.util.Collections.emptyMap(), null, allowMutations);
    }

    public GameplayActionResult giveItem(String itemId, int count, String customName, java.util.List<String> lore, java.util.Map<String, String> customData, boolean allowMutations) {
        return giveItem(itemId, count, customName, lore, customData, null, allowMutations);
    }

    public GameplayActionResult giveItem(String itemId, int count, String customName, java.util.List<String> lore, java.util.Map<String, String> customData, String componentsSnbt, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.giveItem(itemId, count, customName, lore, customData, componentsSnbt);
    }

    public GameplayActionResult damagePlayer(float amount, String damageType, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.damagePlayer(amount, damageType);
    }

    public GameplayActionResult setPlayerHealth(float health, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.setPlayerHealth(health);
    }

    public GameplayActionResult executeCommand(String command, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.executeCommand(command);
    }

    public CommandBatchResult executeCommandBatch(java.util.List<String> commands, boolean stopOnError, boolean includeFeedback, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.executeCommandBatch(commands, stopOnError, includeFeedback);
    }

    public ScreenshotSummary captureScreenshot(String filenamePrefix) {
        return adapter.captureScreenshot(filenamePrefix);
    }

    public ScreenshotSummary captureScreenshot(
        String filenamePrefix,
        String crop,
        int cropMargin,
        boolean annotate,
        boolean annotateEmptySlots,
        boolean grid
    ) {
        return adapter.captureScreenshot(filenamePrefix, crop, cropMargin, annotate, annotateEmptySlots, grid);
    }

    public GameplayActionResult emergencyStop() {
        LOGGER.info("[GameplayController] EMERGENCY STOP TRIGGERED. Halting all gameplay inputs.");
        return adapter.emergencyStop();
    }

    // --- GUI & Extended World Interaction Methods ---

    public GuiStateSummary getGuiState() {
        return adapter.getGuiState();
    }

    public GameplayActionResult openInventoryScreen(boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.openInventoryScreen();
    }

    public GameplayActionResult closeActiveScreen(boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.closeActiveScreen();
    }

    public GameplayActionResult clickGuiSlot(int slotId, int button, String actionType, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.clickGuiSlot(slotId, button, actionType);
    }

    public GameplayActionResult clickGuiButton(int widgetIndex, String widgetLabel, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.clickGuiButton(widgetIndex, widgetLabel);
    }

    public GameplayActionResult writeGuiText(String text, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.writeGuiText(text);
    }

    public GameplayActionResult guiMouseInteract(double x, double y, int button, String action, double scrollDelta, double horizontalDelta, boolean shift, boolean ctrl, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.guiMouseInteract(x, y, button, action, scrollDelta, horizontalDelta, shift, ctrl);
    }

    public GuiActResult guiAct(
        String selector,
        int button,
        String action,
        double scrollDelta,
        double horizontalDelta,
        boolean shift,
        boolean ctrl,
        int waitTicks,
        boolean allowMutations
    ) {
        validateMutationPermission(allowMutations);
        return adapter.guiAct(selector, button, action, scrollDelta, horizontalDelta, shift, ctrl, waitTicks);
    }

    public TargetSummary getTarget() {
        return adapter.getTarget();
    }

    public GameplayActionResult lookAt(double x, double y, double z, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.lookAt(x, y, z);
    }

    public GameplayActionResult mineBlock(int x, int y, int z, int durationMs, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.mineBlock(x, y, z, durationMs);
    }

    public GameplayActionResult placeBlock(int x, int y, int z, String face, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.placeBlock(x, y, z, face);
    }

    public GameplayActionResult interactBlock(int x, int y, int z, String face, String hand, boolean sneak, boolean insideBlock, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.interactBlock(x, y, z, face, hand, sneak, insideBlock);
    }

    public GameplayActionResult equipAccessory(int sourceSlot, String targetAccessorySlot, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.equipAccessory(sourceSlot, targetAccessorySlot);
    }

    public GameplayActionResult selectHotbarSlot(int slotIndex, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.selectHotbarSlot(slotIndex);
    }

    public java.util.List<net.engineeringbridge.telemetry.ChatRingBuffer.ChatEntry> getRecentChat(int limit, String query) {
        return adapter.getRecentChat(limit, query);
    }

    public GameplayActionResult pressKey(int keyCode, String keyName, int durationMs, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.pressKey(keyCode, keyName, durationMs);
    }
}
