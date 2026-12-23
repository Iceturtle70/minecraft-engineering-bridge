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

        String lower = worldName.toLowerCase(Locale.ROOT);

        // Support only the dedicated worlds used by the test suites.
        if (!java.util.Set.of("engineering_autonomous_test_world", "benchmark_test_world",
                "flat_stress_testing").contains(lower)) {
            return true;
        }

        // 2. Resolve canonical paths if FabricLoader is active
        try {
            Class<?> flClass = Class.forName("net.fabricmc.loader.api.FabricLoader");
            Object flInstance = flClass.getMethod("getInstance").invoke(null);
            if (flInstance != null) {
                java.nio.file.Path gameDir = (java.nio.file.Path) flClass.getMethod("getGameDir").invoke(flInstance);
                if (gameDir != null) {
                    java.nio.file.Path canonicalGameDir = gameDir.toRealPath();
                    String gamePath = canonicalGameDir.toString().toLowerCase(Locale.ROOT);

                    // Check if running in primary / productive instance folder
                    boolean isPrimaryInstance = gamePath.contains("instances\\1.21.1\\")
                        || gamePath.endsWith("instances\\1.21.1")
                        || gamePath.contains("instances/1.21.1/")
                        || gamePath.endsWith("instances/1.21.1")
                        || gamePath.contains("instances\\1.21.1-nvidium-bench");

                    if (isPrimaryInstance) {
                        // In primary instance, ONLY permit explicitly marked test saves
                        boolean isExplicitTest = lower.contains("benchmark_test")
                            || lower.contains("flat_stress")
                            || lower.startsWith("test_")
                            || lower.contains("engineering_")
                            || lower.contains("autonomous_test");
                        if (!isExplicitTest) {
                            LOGGER.warning("[Security] Denying mutation in productive instance save: " + worldName);
                            return true;
                        }
                    }

                    // Check actual saves subdirectory path
                    java.nio.file.Path worldDir = gameDir.resolve("saves").resolve(worldName);
                    if (java.nio.file.Files.exists(worldDir)) {
                        String canonicalWorld = worldDir.toRealPath().toString().toLowerCase(Locale.ROOT);
                        if (!worldDir.toRealPath().equals(canonicalGameDir.resolve("saves").resolve(worldName))) {
                            LOGGER.warning("[Security] Denying mutation: canonical world path protected: " + canonicalWorld);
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
        validateMutationPermission(allowMutations);
        return adapter.performPlayerAction(action, hand, durationMs);
    }

    public GameplayActionResult equipItem(int sourceSlot, String destination, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.equipItem(sourceSlot, destination);
    }

    public GameplayActionResult giveItem(String itemId, int count, String customName, boolean allowMutations) {
        return giveItem(itemId, count, customName, java.util.Collections.emptyList(), java.util.Collections.emptyMap(), allowMutations);
    }

    public GameplayActionResult giveItem(String itemId, int count, String customName, java.util.List<String> lore, java.util.Map<String, String> customData, boolean allowMutations) {
        validateMutationPermission(allowMutations);
        return adapter.giveItem(itemId, count, customName, lore, customData);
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

    public ScreenshotSummary captureScreenshot(String filenamePrefix) {
        return adapter.captureScreenshot(filenamePrefix);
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
