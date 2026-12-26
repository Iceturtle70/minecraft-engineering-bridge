package net.engineeringbridge.adapter;

import net.engineeringbridge.gameplay.*;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.LiveErrorRingBuffer;
import net.engineeringbridge.world.WorldActionResult;
import net.engineeringbridge.world.WorldCheckpointSummary;
import net.engineeringbridge.world.WorldRollbackResult;
import net.engineeringbridge.world.WorldSummary;
import net.engineeringbridge.world.perception.*;
import net.engineeringbridge.diagnostics.*;
import net.engineeringbridge.inspection.*;
import net.engineeringbridge.tracer.*;
import net.engineeringbridge.testing.*;
import net.engineeringbridge.snapshot.*;
import net.engineeringbridge.studio.GlslErrorParser;
import net.engineeringbridge.studio.StudioPayloads;

import java.io.File;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class MockMinecraftAdapter implements MinecraftAdapter {
    private final List<WorldSummary> mockWorlds = new CopyOnWriteArrayList<>();
    private volatile boolean inWorld = true;
    private volatile String currentWorld = "Benchmark_Test_World";

    private volatile int renderDistance = 12;
    private volatile int simulationDistance = 12;
    private volatile boolean vsync = false;
    private volatile int maxFps = 190;
    private volatile String graphicsMode = "FANCY";

    private volatile boolean shadersInstalled = false;
    private volatile boolean shadersActive = false;
    private volatile String shaderPack = null;

    private volatile boolean voxyInstalled = false;
    private volatile boolean voxyActive = false;
    private volatile Double voxyDistance = null;

    // Simulated Player State
    private volatile float health = 20.0f;
    private volatile float maxHealth = 20.0f;
    private volatile int foodLevel = 20;
    private volatile float saturation = 5.0f;
    private volatile double posX = 100.0;
    private volatile double posY = 64.0;
    private volatile double posZ = -200.0;
    private volatile float yaw = 0.0f;
    private volatile float pitch = 0.0f;
    private volatile double velX = 0.0;
    private volatile double velY = 0.0;
    private volatile double velZ = 0.0;
    private volatile boolean sprinting = false;
    private volatile boolean sneaking = false;
    private volatile boolean jumping = false;
    private volatile boolean fallFlying = false;

    private final List<StatusEffectSummary> activeEffects = new CopyOnWriteArrayList<>();
    private final List<ItemStackSummary> mainInventory = new CopyOnWriteArrayList<>();
    private final Map<String, ItemStackSummary> armor = new ConcurrentHashMap<>();
    private final List<AccessorySlotSummary> accessories = new CopyOnWriteArrayList<>();
    private final List<String> activeCooldowns = new CopyOnWriteArrayList<>();
    private final net.engineeringbridge.telemetry.ChatRingBuffer mockChatBuffer = new net.engineeringbridge.telemetry.ChatRingBuffer();
    private volatile ItemStackSummary mainHand = ItemStackSummary.empty();
    private volatile ItemStackSummary offHand = ItemStackSummary.empty();
    private volatile int selectedSlot = 0;

    // Perception & Spatial Mock State
    private final Map<String, BlockInspectionSummary> mockBlocks = new ConcurrentHashMap<>();
    private final Map<String, ContainerInspectionSummary> mockContainers = new ConcurrentHashMap<>();
    private final Map<String, EntityInspectionSummary> mockEntities = new ConcurrentHashMap<>();
    private final Map<String, String> mockWatchedBlocks = new ConcurrentHashMap<>();
    private final Map<String, ObservationSnapshotSummary> mockSnapshots = new ConcurrentHashMap<>();

    public MockMinecraftAdapter() {
        mockWorlds.add(new WorldSummary("Benchmark_Test_World", "Benchmark Test World", System.currentTimeMillis() - 3600000, "1.21.1", false));
        mockWorlds.add(new WorldSummary("Flat_Stress_Testing", "Flat Stress Testing", System.currentTimeMillis() - 7200000, "1.21.1", false));

        armor.put("head", ItemStackSummary.empty());
        armor.put("chest", ItemStackSummary.empty());
        armor.put("legs", ItemStackSummary.empty());
        armor.put("feet", ItemStackSummary.empty());

        for (int i = 0; i < 36; i++) {
            mainInventory.add(ItemStackSummary.empty());
        }

        mockChatBuffer.addMessage("SYSTEM", null, "Welcome to Minecraft Engineering Bridge Testbed!");
        initMockPerception();
        initMockDiagnosticsAndRegistries();
    }

    @Override
    public boolean isLive() {
        return false;
    }

    @Override
    public String getMinecraftVersion() {
        return "1.21.1-standalone-mock";
    }

    @Override
    public boolean inGame() {
        return inWorld;
    }

    @Override
    public String getWorldName() {
        return currentWorld;
    }

    @Override
    public String getDimension() {
        return inWorld ? "minecraft:overworld" : null;
    }

    @Override
    public boolean isPaused() {
        return false;
    }

    @Override
    public String getCurrentScreen() {
        return inWorld ? null : "TitleScreen";
    }

    @Override
    public int getCurrentFps() {
        return inWorld ? 144 : 60;
    }

    @Override
    public int getWindowWidth() {
        return 1920;
    }

    @Override
    public int getWindowHeight() {
        return 1080;
    }

    @Override
    public int getRenderDistance() {
        return renderDistance;
    }

    @Override
    public int getSimulationDistance() {
        return simulationDistance;
    }

    @Override
    public boolean isVsync() {
        return vsync;
    }

    @Override
    public int getMaxFps() {
        return maxFps;
    }

    @Override
    public String getGraphicsMode() {
        return graphicsMode;
    }

    @Override
    public void setRenderDistance(int rd) {
        this.renderDistance = rd;
    }

    @Override
    public void setSimulationDistance(int sd) {
        this.simulationDistance = sd;
    }

    @Override
    public void setVsync(boolean vsync) {
        this.vsync = vsync;
    }

    @Override
    public void setMaxFps(int maxFps) {
        this.maxFps = maxFps;
    }

    @Override
    public Boolean isShadersInstalled() {
        return shadersInstalled;
    }

    @Override
    public Boolean isShadersActive() {
        return shadersActive;
    }

    @Override
    public String getCurrentShaderPack() {
        return shaderPack;
    }

    @Override
    public List<String> getAvailableShaderPacks() {
        return List.of("ComplementaryUnbound_r5.2.2.zip", "BSL_v8.2.09.zip");
    }

    @Override
    public void setShadersActive(boolean active) {
        this.shadersActive = active;
    }

    @Override
    public void setShaderPack(String packName) {
        this.shaderPack = packName;
        this.shadersActive = (packName != null && !packName.isBlank() && !packName.equalsIgnoreCase("OFF"));
    }

    @Override
    public Boolean isVoxyInstalled() {
        return voxyInstalled;
    }

    @Override
    public Boolean isVoxyActive() {
        return voxyActive;
    }

    @Override
    public Double getVoxyDistance() {
        return voxyDistance;
    }

    @Override
    public void setVoxyDistance(double distance) {
        this.voxyDistance = distance;
    }

    @Override
    public List<WorldSummary> listWorlds() {
        return Collections.unmodifiableList(mockWorlds);
    }

    @Override
    public WorldActionResult joinSingleplayer(String worldName) {
        this.inWorld = true;
        this.currentWorld = worldName;
        return WorldActionResult.ok("JOIN", worldName, "JOINING_INITIATED");
    }

    @Override
    public WorldActionResult joinMultiplayer(String serverAddress) {
        this.inWorld = true;
        this.currentWorld = serverAddress;
        return WorldActionResult.ok("JOIN", serverAddress, "CONNECTING_INITIATED");
    }

    @Override
    public WorldActionResult leaveWorld() {
        this.inWorld = false;
        this.currentWorld = null;
        return WorldActionResult.ok("LEAVE", null, "DISCONNECTING_INITIATED");
    }

    @Override
    public boolean isWorldReady() {
        return inWorld;
    }

    public void addMockWorld(WorldSummary world) {
        mockWorlds.add(world);
    }

    // --- Autonomous Gameplay Implementation ---

    @Override
    public PlayerStateSummary getPlayerState() {
        if (!inWorld) {
            return PlayerStateSummary.notInGame();
        }
        return new PlayerStateSummary(
            true,
            "AutonomousAgent",
            "00000000-0000-0000-0000-000000000001",
            health,
            maxHealth,
            foodLevel,
            saturation,
            new Position3D(posX, posY, posZ),
            new Rotation2D(yaw, pitch),
            new Position3D(velX, velY, velZ),
            new MovementStates(sprinting, sneaking, jumping, fallFlying, false, false),
            new ArrayList<>(activeEffects),
            new InventorySummary(
                selectedSlot,
                mainHand,
                offHand,
                new HashMap<>(armor),
                new ArrayList<>(mainInventory),
                new ArrayList<>(accessories)
            ),
            new ArrayList<>(activeCooldowns),
            null,
            currentWorld,
            "minecraft:overworld",
            false
        );
    }

    @Override
    public GameplayActionResult setPlayerLook(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = Math.max(-90.0f, Math.min(90.0f, pitch));
        return GameplayActionResult.ok("LOOK", "Player look direction updated to yaw=" + this.yaw + ", pitch=" + this.pitch);
    }

    @Override
    public GameplayActionResult applyPlayerInput(float forward, float sideways, boolean jump, boolean sneak, boolean sprint, int durationMs) {
        this.sprinting = sprint;
        this.sneaking = sneak;
        this.jumping = jump;

        double speed = sprint ? 2.5 : 1.5;
        this.posX += forward * speed;
        this.posZ += sideways * speed;
        if (jump) {
            this.posY += 1.25;
            this.velY = 0.42;
        }
        return GameplayActionResult.ok("INPUT", "Simulated player input for " + durationMs + "ms: forward=" + forward + ", jump=" + jump);
    }

    @Override
    public GameplayActionResult performPlayerAction(String action, String hand, int durationMs) {
        return performPlayerAction(action, hand, durationMs, false);
    }

    @Override
    public GameplayActionResult performPlayerAction(String action, String hand, int durationMs, boolean sneak) {
        if (action == null) return GameplayActionResult.failed("ACTION", "Action cannot be null");
        String act = action.toUpperCase();

        switch (act) {
            case "USE":
            case "EAT":
                ItemStackSummary held = "OFF_HAND".equalsIgnoreCase(hand) ? offHand : mainHand;
                if (!held.isEmpty()) {
                    if (held.itemId().contains("golden_apple") || held.itemId().contains("apple") || held.itemId().contains("bread")) {
                        this.foodLevel = Math.min(20, this.foodLevel + 4);
                        this.saturation = Math.min(20.0f, this.saturation + 9.6f);
                        if (held.itemId().contains("golden_apple")) {
                            activeEffects.removeIf(e -> e.id().equals("minecraft:regeneration") || e.id().equals("minecraft:absorption"));
                            activeEffects.add(new StatusEffectSummary("minecraft:regeneration", 1, 100, 5.0));
                            activeEffects.add(new StatusEffectSummary("minecraft:absorption", 0, 2400, 120.0));
                        }
                        // Consume 1 item
                        int newCount = held.count() - 1;
                        ItemStackSummary updated = newCount > 0
                            ? new ItemStackSummary(held.itemId(), newCount, held.customName(), held.lore(), held.glint(), held.enchantments(), held.componentsSnbt())
                            : ItemStackSummary.empty();
                        if ("OFF_HAND".equalsIgnoreCase(hand)) {
                            this.offHand = updated;
                        } else {
                            this.mainHand = updated;
                            if (selectedSlot >= 0 && selectedSlot < mainInventory.size()) {
                                mainInventory.set(selectedSlot, updated);
                            }
                        }
                        return GameplayActionResult.ok(act, "Consumed item " + held.itemId() + ". Effects updated.", Map.of("action_result", "CONSUME", "sneak", sneak));
                    } else if (held.itemId().contains("firework_rocket")) {
                        if (this.fallFlying) {
                            this.velX *= 1.5;
                            this.velZ *= 1.5;
                            return GameplayActionResult.ok(act, "Used firework rocket for elytra boost.", Map.of("action_result", "SUCCESS", "sneak", sneak));
                        }
                    }
                }
                return GameplayActionResult.ok(act, "Used hand " + hand + " for " + durationMs + "ms (sneak=" + sneak + ")", Map.of("action_result", "SUCCESS", "sneak", sneak));

            case "ATTACK":
                return GameplayActionResult.ok("ATTACK", "Simulated attack / left click.");

            case "SWAP_HANDS":
                ItemStackSummary temp = this.mainHand;
                this.mainHand = this.offHand;
                this.offHand = temp;
                return GameplayActionResult.ok("SWAP_HANDS", "Swapped main hand and offhand items.");

            case "DROP":
                this.mainHand = ItemStackSummary.empty();
                if (selectedSlot >= 0 && selectedSlot < mainInventory.size()) {
                    mainInventory.set(selectedSlot, ItemStackSummary.empty());
                }
                return GameplayActionResult.ok("DROP", "Dropped item from main hand.");

            case "DOUBLE_JUMP":
                this.posY += 1.5;
                this.velY = 0.5;
                return GameplayActionResult.ok("DOUBLE_JUMP", "Double jump executed.");

            default:
                return GameplayActionResult.ok(act, "Action " + act + " acknowledged.");
        }
    }

    @Override
    public GameplayActionResult equipItem(int sourceSlot, String destination) {
        if (sourceSlot < 0 || sourceSlot >= mainInventory.size()) {
            return GameplayActionResult.failed("EQUIP", "Invalid source slot: " + sourceSlot);
        }
        ItemStackSummary sourceItem = mainInventory.get(sourceSlot);
        if (sourceItem.isEmpty()) {
            return GameplayActionResult.failed("EQUIP", "Source slot " + sourceSlot + " is empty.");
        }

        String dest = (destination != null) ? destination.toUpperCase() : "MAIN_HAND";
        switch (dest) {
            case "MAIN_HAND":
                this.selectedSlot = Math.min(8, Math.max(0, sourceSlot));
                this.mainHand = sourceItem;
                break;
            case "OFF_HAND":
                this.offHand = sourceItem;
                mainInventory.set(sourceSlot, ItemStackSummary.empty());
                break;
            case "HEAD":
            case "HELMET":
                armor.put("head", sourceItem);
                mainInventory.set(sourceSlot, ItemStackSummary.empty());
                break;
            case "CHEST":
            case "CHESTPLATE":
                armor.put("chest", sourceItem);
                mainInventory.set(sourceSlot, ItemStackSummary.empty());
                if (sourceItem.itemId().contains("elytra")) {
                    this.fallFlying = true;
                }
                break;
            case "LEGS":
            case "LEGGINGS":
                armor.put("legs", sourceItem);
                mainInventory.set(sourceSlot, ItemStackSummary.empty());
                break;
            case "FEET":
            case "BOOTS":
                armor.put("feet", sourceItem);
                mainInventory.set(sourceSlot, ItemStackSummary.empty());
                break;
            default:
                if (dest.startsWith("ACCESSORY") || dest.startsWith("TRINKET")) {
                    accessories.add(new AccessorySlotSummary("mock", dest, accessories.size(), sourceItem));
                    mainInventory.set(sourceSlot, ItemStackSummary.empty());
                    break;
                }
                return GameplayActionResult.failed("EQUIP", "Unknown destination: " + destination);
        }
        return GameplayActionResult.ok("EQUIP", "Equipped item from slot " + sourceSlot + " to " + dest);
    }

    @Override
    public GameplayActionResult giveItem(String itemId, int count, String customName) {
        return giveItem(itemId, count, customName, Collections.emptyList(), Collections.emptyMap(), null);
    }

    @Override
    public GameplayActionResult giveItem(String itemId, int count, String customName, List<String> lore, Map<String, String> customData) {
        return giveItem(itemId, count, customName, lore, customData, null);
    }

    @Override
    public GameplayActionResult giveItem(String itemId, int count, String customName, List<String> lore, Map<String, String> customData, String componentsSnbt) {
        if (itemId == null || itemId.isBlank()) {
            return GameplayActionResult.failed("GIVE", "Item ID cannot be empty");
        }
        boolean glint = itemId.contains("golden_apple") || itemId.contains("star") || (customName != null && customName.contains("🌸"));
        List<String> effectiveLore = (lore != null && !lore.isEmpty()) ? lore : (customName != null ? List.of("§7Simulated test item") : Collections.emptyList());
        ItemStackSummary newItem = new ItemStackSummary(
            itemId,
            Math.max(1, count),
            customName != null ? customName : itemId,
            effectiveLore,
            glint,
            Collections.emptyMap(),
            (componentsSnbt != null && !componentsSnbt.isBlank()) ? componentsSnbt : null
        );

        // Put in main hand and hotbar slot 0
        this.selectedSlot = 0;
        this.mainHand = newItem;
        mainInventory.set(0, newItem);
        return GameplayActionResult.ok("GIVE", "Gave " + count + "x " + itemId + " to player.");
    }

    @Override
    public GameplayActionResult damagePlayer(float amount, String damageType) {
        this.health = Math.max(0.0f, this.health - amount);
        if (this.health <= 6.0f) {
            // Simulate absorption rescue if medallion is equipped
            for (AccessorySlotSummary acc : this.accessories) {
                if (acc.item() != null && (acc.item().itemId().contains("heart_of_the_sea") || (acc.item().customName() != null && acc.item().customName().contains("Medallion")))) {
                    this.activeEffects.removeIf(e -> e.id().equals("minecraft:absorption"));
                    this.activeEffects.add(new StatusEffectSummary("minecraft:absorption", 60 * 20, 0, 60.0));
                    break;
                }
            }
        }
        return GameplayActionResult.ok("DAMAGE", "Inflicted " + amount + " " + damageType + " damage. Current health: " + this.health);
    }

    @Override
    public GameplayActionResult setPlayerHealth(float health) {
        this.health = Math.max(0.5f, health);
        if (this.health <= 6.0f) {
            for (AccessorySlotSummary acc : this.accessories) {
                if (acc.item() != null && (acc.item().itemId().contains("heart_of_the_sea") || (acc.item().customName() != null && acc.item().customName().contains("Medallion")))) {
                    this.activeEffects.removeIf(e -> e.id().equals("minecraft:absorption"));
                    this.activeEffects.add(new StatusEffectSummary("minecraft:absorption", 60 * 20, 0, 60.0));
                    break;
                }
            }
        }
        return GameplayActionResult.ok("SET_HEALTH", "Set player health to " + this.health);
    }

    @Override
    public GameplayActionResult executeCommand(String command) {
        if (command == null || command.isBlank()) {
            return GameplayActionResult.failed("COMMAND", "Command cannot be empty");
        }
        String cleanCmd = command.replaceFirst("^/", "").trim();
        if (cleanCmd.startsWith("fail") || cleanCmd.startsWith("unknown")) {
            return GameplayActionResult.ok(
                "COMMAND",
                "Command failed: /" + cleanCmd,
                Map.of(
                    "feedback", List.of("Unknown or incomplete command: " + cleanCmd),
                    "command_success", false,
                    "command_result", 0
                )
            );
        }
        if (cleanCmd.startsWith("damage")) {
            this.health = Math.max(4.0f, this.health - 15.0f);
            boolean hasMedallion = accessories.stream().anyMatch(a -> a.item() != null &&
                (a.item().itemId().contains("heart_of_the_sea") ||
                 (a.item().customName() != null && a.item().customName().contains("Shield Medallion"))));
            if (hasMedallion && this.health <= 6.0f) {
                activeEffects.removeIf(e -> e.id().equals("minecraft:absorption"));
                activeEffects.add(new StatusEffectSummary("minecraft:absorption", 0, 1200, 60.0));
            }
        } else if (cleanCmd.startsWith("effect give") && cleanCmd.contains("absorption")) {
            activeEffects.removeIf(e -> e.id().equals("minecraft:absorption"));
            activeEffects.add(new StatusEffectSummary("minecraft:absorption", 0, 1200, 60.0));
        }
        return GameplayActionResult.ok(
            "COMMAND",
            "Simulated execution of command: /" + cleanCmd,
            Map.of(
                "feedback", List.of("Executed: /" + cleanCmd),
                "command_success", true,
                "command_result", 1
            )
        );
    }

    @Override
    public CommandBatchResult executeCommandBatch(List<String> commands, boolean stopOnError, boolean includeFeedback) {
        if (commands == null || commands.isEmpty()) {
            return CommandBatchResult.failed("Command list cannot be empty");
        }
        long startNs = System.nanoTime();
        List<CommandExecutionResult> results = new ArrayList<>();
        int succeeded = 0;
        int failed = 0;
        boolean stoppedEarly = false;

        for (int i = 0; i < commands.size(); i++) {
            String raw = commands.get(i);
            String clean = raw == null ? "" : raw.replaceFirst("^/", "").trim();
            if (clean.isEmpty()) {
                failed++;
                results.add(new CommandExecutionResult(i, clean, false, 0, List.of("Empty command")));
                if (stopOnError) {
                    stoppedEarly = true;
                    break;
                }
                continue;
            }
            GameplayActionResult single = executeCommand(clean);
            boolean ok = single.success();
            int val = ok ? 1 : 0;
            List<String> fb = List.of();
            if (single.details() instanceof Map<?, ?> map) {
                Object cs = map.get("command_success");
                if (cs instanceof Boolean b) ok = b;
                Object cr = map.get("command_result");
                if (cr instanceof Number n) val = n.intValue();
                Object fObj = map.get("feedback");
                if (fObj instanceof List<?> list && (includeFeedback || !ok)) {
                    List<String> tmp = new ArrayList<>();
                    for (Object o : list) tmp.add(String.valueOf(o));
                    fb = tmp;
                }
            }
            if (ok) succeeded++;
            else failed++;
            results.add(new CommandExecutionResult(i, clean, ok, val, fb));
            if (!ok && stopOnError) {
                stoppedEarly = true;
                break;
            }
        }
        long elapsedMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        return new CommandBatchResult(failed == 0, commands.size(), succeeded, failed, stoppedEarly, elapsedMs, results, null);
    }

    @Override
    public ScreenshotSummary captureScreenshot(String filenamePrefix) {
        return captureScreenshot(filenamePrefix, "full", 24, false, false, false);
    }

    @Override
    public ScreenshotSummary captureScreenshot(
        String filenamePrefix,
        String crop,
        int cropMargin,
        boolean annotate,
        boolean annotateEmptySlots,
        boolean grid
    ) {
        String pfx = (filenamePrefix != null && !filenamePrefix.isBlank()) ? filenamePrefix : "screenshot";
        String filename = pfx + "_" + System.currentTimeMillis() + ".png";
        String path = new File("./screenshots/" + filename).getAbsolutePath();
        boolean isCropped = crop != null && !"full".equalsIgnoreCase(crop) && !crop.isBlank();
        int w = isCropped ? (176 + cropMargin * 2) : 1920;
        int h = isCropped ? (166 + cropMargin * 2) : 1080;
        Map<String, String> legend = new LinkedHashMap<>();
        if (annotate && guiActive) {
            for (GuiWidgetSummary wg : mockGuiWidgets) {
                legend.put("W" + wg.index(), wg.tooltip() != null && !wg.tooltip().isBlank() ? wg.tooltip() : wg.text());
            }
            for (GuiSlotSummary sl : mockGuiSlots) {
                if (annotateEmptySlots || (sl.item() != null && !sl.item().isEmpty())) {
                    legend.put("S" + sl.slotId(), sl.item() != null ? sl.item().itemId() : "minecraft:air");
                }
            }
        }
        return ScreenshotSummary.okDetailed(filename, path, w, h, 1920, 1080, isCropped, annotate, 1.0, legend);
    }

    @Override
    public GameplayActionResult emergencyStop() {
        this.sprinting = false;
        this.sneaking = false;
        this.jumping = false;
        this.velX = 0;
        this.velY = 0;
        this.velZ = 0;
        this.guiActive = false;
        this.mockScreenClass = null;
        return GameplayActionResult.ok("EMERGENCY_STOP", "All inputs halted and states neutralized.");
    }

    // --- GUI & Extended World Interaction Mock Implementations ---

    private volatile boolean guiActive = false;
    private volatile String mockScreenClass = null;
    private volatile String mockScreenTitle = null;
    private volatile String mockScreenType = null;
    private final List<GuiSlotSummary> mockGuiSlots = new CopyOnWriteArrayList<>();
    private final List<GuiWidgetSummary> mockGuiWidgets = new CopyOnWriteArrayList<>();

    @Override
    public GuiStateSummary getGuiState() {
        if (!guiActive) {
            return GuiStateSummary.none();
        }
        return new GuiStateSummary(
            true,
            mockScreenClass,
            mockScreenTitle,
            mockGuiSlots.size(),
            new ArrayList<>(mockGuiSlots),
            new ArrayList<>(mockGuiWidgets),
            427,
            240,
            125,
            37,
            176,
            166,
            mockScreenType
        );
    }

    @Override
    public GameplayActionResult openInventoryScreen() {
        this.guiActive = true;
        this.mockScreenClass = "InventoryScreen";
        this.mockScreenTitle = "Crafting";
        this.mockScreenType = "minecraft:player_inventory";
        mockGuiSlots.clear();
        for (int i = 0; i < 46; i++) {
            ItemStackSummary item = (i < mainInventory.size()) ? mainInventory.get(i) : ItemStackSummary.empty();
            mockGuiSlots.add(new GuiSlotSummary(i, 8 + (i % 9) * 18, 18 + (i / 9) * 18, item));
        }
        mockGuiWidgets.clear();
        mockGuiWidgets.add(new GuiWidgetSummary(0, "ButtonWidget", "Recipe Book", 104, 61, 20, 18, true, true, "Toggle Recipe Book", 0));
        return GameplayActionResult.ok("GUI_OPEN", "Opened InventoryScreen.");
    }

    @Override
    public GameplayActionResult closeActiveScreen() {
        this.guiActive = false;
        this.mockScreenClass = null;
        this.mockScreenTitle = null;
        this.mockScreenType = null;
        mockGuiSlots.clear();
        mockGuiWidgets.clear();
        return GameplayActionResult.ok("GUI_CLOSE", "Closed active screen.");
    }

    @Override
    public GameplayActionResult clickGuiSlot(int slotId, int button, String actionType) {
        if (!guiActive) {
            return GameplayActionResult.failed("GUI_SLOT", "No active GUI screen open.");
        }
        if (slotId < 0 || slotId >= mockGuiSlots.size()) {
            return GameplayActionResult.failed("GUI_SLOT", "Slot index out of bounds: " + slotId);
        }
        return GameplayActionResult.ok("GUI_SLOT", "Clicked slot " + slotId + " with button " + button + " action=" + actionType);
    }

    @Override
    public GameplayActionResult clickGuiButton(int widgetIndex, String widgetLabel) {
        if (!guiActive) {
            return GameplayActionResult.failed("GUI_BUTTON", "No active GUI screen open.");
        }
        return GameplayActionResult.ok("GUI_BUTTON", "Clicked widget index=" + widgetIndex + " label=" + widgetLabel);
    }

    @Override
    public GameplayActionResult writeGuiText(String text) {
        if (!guiActive) {
            return GameplayActionResult.failed("GUI_TEXT", "No active GUI screen open.");
        }
        return GameplayActionResult.ok("GUI_TEXT", "Entered text into active GUI: " + text);
    }

    @Override
    public GameplayActionResult guiMouseInteract(double x, double y, int button, String action, double scrollDelta, double horizontalDelta, boolean shift, boolean ctrl) {
        if (!guiActive) {
            return GameplayActionResult.failed("GUI_MOUSE", "No active GUI screen open.");
        }
        String act = action != null ? action.toUpperCase(Locale.ROOT) : "CLICK";
        return GameplayActionResult.ok(
            "GUI_MOUSE",
            "Executed " + act + " at (" + x + ", " + y + ") button=" + button + " shift=" + shift + " ctrl=" + ctrl,
            Map.of(
                "handled", true,
                "action", act,
                "button", button,
                "x", x,
                "y", y,
                "shift", shift,
                "ctrl", ctrl,
                "screen_before", mockScreenClass != null ? mockScreenClass : "",
                "screen_after", mockScreenClass != null ? mockScreenClass : ""
            )
        );
    }

    @Override
    public TargetSummary getTarget() {
        return new TargetSummary(
            "BLOCK",
            new Position3D(100.0, 64.0, -195.0),
            "minecraft:cherry_log",
            "up",
            null,
            null,
            null,
            4.5
        );
    }

    @Override
    public GameplayActionResult lookAt(double targetX, double targetY, double targetZ) {
        double dx = targetX - this.posX;
        double dy = targetY - (this.posY + 1.62);
        double dz = targetZ - this.posZ;
        double r = Math.sqrt(dx * dx + dz * dz);
        this.yaw = (float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
        this.pitch = (float) (-(Math.atan2(dy, r) * 180.0 / Math.PI));
        return GameplayActionResult.ok("LOOK_AT", "Oriented gaze to target (" + targetX + ", " + targetY + ", " + targetZ + ") -> yaw=" + this.yaw + ", pitch=" + this.pitch);
    }

    @Override
    public GameplayActionResult mineBlock(int x, int y, int z, int durationMs) {
        String key = x + ":" + y + ":" + z;
        mockBlocks.put(key, new BlockInspectionSummary(
            new Position3D(x, y, z), "minecraft:air", "minecraft", Map.of(),
            false, true, true, false, true, false, false, 0.0f, 15, 0, 15,
            List.of(), List.of(), FluidStateSummary.ofEmpty(), null, true, null,
            new ChunkLocationSummary(x >> 4, z >> 4, true),
            PerceptionMetadata.verified(getDimension(), "MOCK")
        ));
        return GameplayActionResult.ok("MINE", "Mined block at (" + x + ", " + y + ", " + z + ") for " + durationMs + "ms");
    }

    @Override
    public GameplayActionResult placeBlock(int x, int y, int z, String face) {
        String key = x + ":" + y + ":" + z;
        mockBlocks.put(key, new BlockInspectionSummary(
            new Position3D(x, y, z), "minecraft:cobblestone", "minecraft", Map.of(),
            true, false, false, false, false, false, true, 2.0f, 0, 0, 0,
            List.of(new BoundingBoxSummary(x, y, z, x + 1, y + 1, z + 1)),
            List.of(new BoundingBoxSummary(x, y, z, x + 1, y + 1, z + 1)),
            FluidStateSummary.ofEmpty(), null, true, "minecraft:pickaxe",
            new ChunkLocationSummary(x >> 4, z >> 4, true),
            PerceptionMetadata.verified(getDimension(), "MOCK")
        ));
        return GameplayActionResult.ok("PLACE", "Placed held block against (" + x + ", " + y + ", " + z + ") face=" + face);
    }

    @Override
    public GameplayActionResult interactBlock(int x, int y, int z, String face, String hand, boolean sneak, boolean insideBlock) {
        String f = (face != null && !face.isBlank()) ? face.toLowerCase(Locale.ROOT) : "up";
        String h = (hand != null && !hand.isBlank()) ? hand.toUpperCase(Locale.ROOT) : "MAIN_HAND";
        return GameplayActionResult.ok(
            "INTERACT_BLOCK",
            "Interacted with block at (" + x + ", " + y + ", " + z + ") face=" + f + " hand=" + h + " sneak=" + sneak,
            Map.of(
                "action_result", "SUCCESS",
                "sneak", sneak,
                "hand", h,
                "face", f
            )
        );
    }

    @Override
    public GameplayActionResult equipAccessory(int sourceSlot, String targetAccessorySlot) {
        if (sourceSlot < 0 || sourceSlot >= mainInventory.size()) {
            return GameplayActionResult.failed("EQUIP_ACCESSORY", "Invalid source slot: " + sourceSlot);
        }
        ItemStackSummary item = mainInventory.get(sourceSlot);
        if (item.isEmpty()) {
            return GameplayActionResult.failed("EQUIP_ACCESSORY", "Source slot " + sourceSlot + " is empty.");
        }
        accessories.add(new AccessorySlotSummary("mock", targetAccessorySlot != null ? targetAccessorySlot : "hat", accessories.size(), item));
        mainInventory.set(sourceSlot, ItemStackSummary.empty());
        return GameplayActionResult.ok("EQUIP_ACCESSORY", "Equipped item " + item.itemId() + " into accessory slot: " + targetAccessorySlot);
    }

    @Override
    public GameplayActionResult selectHotbarSlot(int slotIndex) {
        if (slotIndex < 0 || slotIndex > 8) {
            return GameplayActionResult.failed("HOTBAR", "Slot index must be between 0 and 8, got: " + slotIndex);
        }
        this.selectedSlot = slotIndex;
        if (slotIndex >= 0 && slotIndex < mainInventory.size()) {
            this.mainHand = mainInventory.get(slotIndex);
        }
        return GameplayActionResult.ok("HOTBAR", "Active hotbar slot set to " + slotIndex);
    }

    @Override
    public List<net.engineeringbridge.telemetry.ChatRingBuffer.ChatEntry> getRecentChat(int limit, String query) {
        return mockChatBuffer.getRecentMessages(limit, query);
    }

    public void addMockChatMessage(String type, String sender, String content) {
        mockChatBuffer.addMessage(type, sender, content);
    }

    @Override
    public GameplayActionResult pressKey(int keyCode, String keyName, int durationMs) {
        int code = keyCode;
        if (code <= 0 && keyName != null) {
            String upper = keyName.trim().toUpperCase();
            if (upper.equals("ESCAPE") || upper.equals("ESC")) code = 256;
            else if (upper.equals("K")) code = 75;
            else if (upper.length() == 1) code = (int) upper.charAt(0);
        }
        if (code == 256) {
            this.guiActive = false;
            this.mockScreenClass = null;
            this.mockScreenTitle = null;
            this.mockGuiWidgets.clear();
            return GameplayActionResult.ok("KEY_PRESS", "Pressed ESC: Closed active screen.");
        } else if (code == 75) {
            this.guiActive = true;
            this.mockScreenClass = "org.example.examplebridge.gui.ExampleBridgeScreen";
            this.mockScreenTitle = "Example Bridge Milestones";
            this.mockGuiWidgets.clear();
            this.mockGuiWidgets.add(new GuiWidgetSummary(0, "BUTTON", "Tab: Items", 10, 10, 80, 20, true, true));
            this.mockGuiWidgets.add(new GuiWidgetSummary(1, "BUTTON", "Tab: Milestones", 95, 10, 90, 20, true, true));
            this.mockGuiWidgets.add(new GuiWidgetSummary(2, "BUTTON", "Close", 190, 10, 50, 20, true, true));
            return GameplayActionResult.ok("KEY_PRESS", "Pressed K: Opened ExampleBridgeScreen.");
        }
        return GameplayActionResult.ok("KEY_PRESS", "Simulated key press: code=" + code + ", name=" + keyName);
    }

    // ==========================================
    // Autonomous World Perception 3.0 Mock Logic
    // ==========================================

    private void initMockPerception() {
        // 1. Oak stairs at (102, 64, -200)
        Map<String, String> stairProps = new HashMap<>();
        stairProps.put("facing", "north");
        stairProps.put("half", "bottom");
        stairProps.put("shape", "straight");
        stairProps.put("waterlogged", "false");
        mockBlocks.put("102:64:-200", new BlockInspectionSummary(
            new Position3D(102, 64, -200),
            "minecraft:oak_stairs",
            "minecraft",
            stairProps,
            true, false, false, false, false, true, false, 2.0f, 0, 0, 0,
            List.of(new BoundingBoxSummary(102, 64, -200, 103, 64.5, -199)),
            List.of(new BoundingBoxSummary(102, 64, -200, 103, 65, -199)),
            FluidStateSummary.ofEmpty(),
            null,
            true,
            "minecraft:axe",
            new ChunkLocationSummary(6, -13, true),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));

        // 2. Oak door (closed) at (103, 64, -200)
        Map<String, String> doorPropsClosed = new HashMap<>();
        doorPropsClosed.put("facing", "east");
        doorPropsClosed.put("half", "lower");
        doorPropsClosed.put("open", "false");
        doorPropsClosed.put("hinge", "left");
        mockBlocks.put("103:64:-200", new BlockInspectionSummary(
            new Position3D(103, 64, -200),
            "minecraft:oak_door",
            "minecraft",
            doorPropsClosed,
            true, true, false, false, false, true, false, 3.0f, 0, 0, 0,
            List.of(new BoundingBoxSummary(103, 64, -200, 103.1875, 65, -199)),
            List.of(new BoundingBoxSummary(103, 64, -200, 103.1875, 65, -199)),
            FluidStateSummary.ofEmpty(),
            null,
            true,
            "minecraft:axe",
            new ChunkLocationSummary(6, -13, true),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));

        // 3. Oak door (open) at (103, 64, -199)
        Map<String, String> doorPropsOpen = new HashMap<>();
        doorPropsOpen.put("facing", "east");
        doorPropsOpen.put("half", "lower");
        doorPropsOpen.put("open", "true");
        doorPropsOpen.put("hinge", "left");
        mockBlocks.put("103:64:-199", new BlockInspectionSummary(
            new Position3D(103, 64, -199),
            "minecraft:oak_door",
            "minecraft",
            doorPropsOpen,
            false, true, false, false, false, true, false, 3.0f, 0, 0, 0,
            List.of(new BoundingBoxSummary(103, 64, -199, 104, 65, -198.8125)),
            List.of(new BoundingBoxSummary(103, 64, -199, 104, 65, -198.8125)),
            FluidStateSummary.ofEmpty(),
            null,
            true,
            "minecraft:axe",
            new ChunkLocationSummary(6, -13, true),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));

        // 4. Chest at (104, 64, -200)
        List<ContainerSlotSummary> chestSlots = new ArrayList<>();
        chestSlots.add(new ContainerSlotSummary(0, "minecraft:diamond", 3, 64, "Shiny Gem", List.of("Ancient stone"), Map.of()));
        chestSlots.add(new ContainerSlotSummary(1, "minecraft:golden_apple", 2, 64, "Enchanted Apple", List.of(), Map.of()));
        for (int i = 2; i < 27; i++) {
            chestSlots.add(ContainerSlotSummary.empty(i));
        }
        ContainerInspectionSummary chestSummary = new ContainerInspectionSummary(
            new Position3D(104, 64, -200),
            "minecraft:chest",
            "Test Loot Chest",
            27,
            chestSlots,
            null, null, null, null, null, null,
            List.of(),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK"),
            "{id:\"minecraft:chest\",x:104,y:64,z:-200}",
            "{\"id\":\"minecraft:chest\",\"x\":104,\"y\":64,\"z\":-200}",
            "VANILLA_INVENTORY",
            null
        );
        mockContainers.put("104:64:-200", chestSummary);
        mockBlocks.put("104:64:-200", new BlockInspectionSummary(
            new Position3D(104, 64, -200),
            "minecraft:chest",
            "minecraft",
            Map.of("facing", "south", "type", "single", "waterlogged", "false"),
            true, false, false, false, false, false, false, 2.5f, 0, 0, 0,
            List.of(new BoundingBoxSummary(104.0625, 64, -199.9375, 104.9375, 64.875, -199.0625)),
            List.of(new BoundingBoxSummary(104.0625, 64, -199.9375, 104.9375, 64.875, -199.0625)),
            FluidStateSummary.ofEmpty(),
            "minecraft:chest",
            true,
            "minecraft:axe",
            new ChunkLocationSummary(6, -13, true),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));

        // 5. Furnace at (105, 64, -200)
        List<ContainerSlotSummary> furnaceSlots = new ArrayList<>();
        furnaceSlots.add(new ContainerSlotSummary(0, "minecraft:raw_iron", 5, 64, null, List.of(), Map.of()));
        furnaceSlots.add(new ContainerSlotSummary(1, "minecraft:coal", 8, 64, null, List.of(), Map.of()));
        furnaceSlots.add(new ContainerSlotSummary(2, "minecraft:iron_ingot", 2, 64, null, List.of(), Map.of()));
        ContainerInspectionSummary furnaceSummary = new ContainerInspectionSummary(
            new Position3D(105, 64, -200),
            "minecraft:furnace",
            "Smelter",
            3,
            furnaceSlots,
            50, 200, 120, 1600, null, null,
            List.of(),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK"),
            "{id:\"minecraft:furnace\",BurnTime:120s,CookTime:50s,CookTimeTotal:200s}",
            "{\"id\":\"minecraft:furnace\",\"BurnTime\":120,\"CookTime\":50,\"CookTimeTotal\":200}",
            "VANILLA_INVENTORY",
            null
        );
        mockContainers.put("105:64:-200", furnaceSummary);
        mockBlocks.put("105:64:-200", new BlockInspectionSummary(
            new Position3D(105, 64, -200),
            "minecraft:furnace",
            "minecraft",
            Map.of("facing", "north", "lit", "true"),
            true, false, false, false, false, false, true, 3.5f, 13, 13, 0,
            List.of(new BoundingBoxSummary(105, 64, -200, 106, 65, -199)),
            List.of(new BoundingBoxSummary(105, 64, -200, 106, 65, -199)),
            FluidStateSummary.ofEmpty(),
            "minecraft:furnace",
            true,
            "minecraft:pickaxe",
            new ChunkLocationSummary(6, -13, true),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));

        // 6. Mod Block: techmod:quantum_generator at (106, 64, -200)
        mockBlocks.put("106:64:-200", new BlockInspectionSummary(
            new Position3D(106, 64, -200),
            "techmod:quantum_generator",
            "techmod",
            Map.of("active", "true", "tier", "3"),
            true, false, false, false, false, false, true, 5.0f, 8, 8, 0,
            List.of(new BoundingBoxSummary(106, 64, -200, 107, 65, -199)),
            List.of(new BoundingBoxSummary(106, 64, -200, 107, 65, -199)),
            FluidStateSummary.ofEmpty(),
            "techmod:quantum_generator_be",
            true,
            "minecraft:pickaxe",
            new ChunkLocationSummary(6, -13, true),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));

        // 6b. Non-container BlockEntity: minecraft:beacon at (107, 64, -200)
        mockContainers.put("107:64:-200", new ContainerInspectionSummary(
            new Position3D(107, 64, -200),
            "minecraft:beacon",
            "minecraft:beacon",
            0,
            List.of(),
            null, null, null, null, null, null,
            List.of(),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK"),
            "{id:\"minecraft:beacon\",Levels:4,Primary:1,x:107,y:64,z:-200}",
            "{\"id\":\"minecraft:beacon\",\"Levels\":4,\"Primary\":1,\"x\":107,\"y\":64,\"z\":-200}",
            "BLOCK_ENTITY_ONLY",
            null
        ));

        // 6c. Fabric Transfer API Storage: toms_storage:inventory_connector at (109, 64, -200)
        mockContainers.put("109:64:-200", new ContainerInspectionSummary(
            new Position3D(109, 64, -200),
            "toms_storage:inventory_connector",
            "Tom's Inventory Connector",
            288,
            List.of(
                new ContainerSlotSummary(0, "minecraft:iron_ingot", 256, 256, "Iron Ingot", List.of(), Map.of()),
                new ContainerSlotSummary(42, "minecraft:oak_planks", 512, 512, "Oak Planks", List.of(), Map.of())
            ),
            null, null, null, null, null, null,
            List.of(),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK"),
            "{id:\"toms_storage:inventory_connector\",x:109,y:64,z:-200}",
            "{\"id\":\"toms_storage:inventory_connector\",\"x\":109,\"y\":64,\"z\":-200}",
            "FABRIC_TRANSFER_API",
            "up"
        ));

        // 7. Mob: Zombie at (105.0, 64.0, -195.0)
        String zombieUuid = "11111111-2222-3333-4444-555555555555";
        mockEntities.put(zombieUuid, new EntityInspectionSummary(
            zombieUuid,
            "minecraft:zombie",
            "MONSTER",
            "Test Zombie",
            new Position3D(105.0, 64.0, -195.0),
            new Position3D(0.1, 0.0, 0.0),
            new Rotation2D(45.0f, 0.0f),
            45.0f,
            new BoundingBoxSummary(104.7, 64.0, -195.3, 105.3, 65.95, -194.7),
            0.6f, 1.95f,
            true, false, false, false, false, false, false, true,
            20.0f, 20.0f, 0.0f,
            300,
            List.of(),
            new ItemStackSummary("minecraft:iron_sword", 1, "Iron Sword", List.of(), false, Map.of()),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            null,
            7.07,
            true,
            false,
            Map.of("isBaby", "false"),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));

        // 8. Dropped Item: Golden Apple (count 5) at (102.0, 64.0, -198.0)
        String itemUuid = "99999999-8888-7777-6666-555555555555";
        mockEntities.put(itemUuid, new EntityInspectionSummary(
            itemUuid,
            "minecraft:item",
            "ITEM",
            "Golden Apple Stack",
            new Position3D(102.0, 64.0, -198.0),
            new Position3D(0.0, -0.04, 0.0),
            new Rotation2D(0.0f, 0.0f),
            0.0f,
            new BoundingBoxSummary(101.875, 64.0, -198.125, 102.125, 64.25, -197.875),
            0.25f, 0.25f,
            true, false, false, false, false, false, false, true,
            5.0f, 5.0f, 0.0f,
            300,
            List.of(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            ItemStackSummary.empty(),
            new ItemStackSummary("minecraft:golden_apple", 5, "Golden Apple", List.of(), false, Map.of()),
            2.82,
            true,
            true,
            Map.of("pickupDelay", "0"),
            PerceptionMetadata.verified("minecraft:overworld", "MOCK")
        ));
    }

    @Override
    public BlockInspectionSummary inspectBlock(int x, int y, int z) {
        if (Math.abs(x) > 10000 || Math.abs(z) > 10000) {
            return BlockInspectionSummary.notLoaded(x, y, z, getDimension());
        }
        String key = x + ":" + y + ":" + z;
        BlockInspectionSummary existing = mockBlocks.get(key);
        if (existing != null) {
            return existing;
        }

        if (y <= 63) {
            return new BlockInspectionSummary(
                new Position3D(x, y, z),
                y == 63 ? "minecraft:grass_block" : "minecraft:stone",
                "minecraft",
                Map.of(),
                true, false, false, false, false, false, true, 1.5f, 0, 0, 0,
                List.of(new BoundingBoxSummary(x, y, z, x + 1, y + 1, z + 1)),
                List.of(new BoundingBoxSummary(x, y, z, x + 1, y + 1, z + 1)),
                FluidStateSummary.ofEmpty(),
                null,
                true,
                "minecraft:shovel",
                new ChunkLocationSummary(x >> 4, z >> 4, true),
                PerceptionMetadata.verified(getDimension(), "MOCK")
            );
        } else {
            return new BlockInspectionSummary(
                new Position3D(x, y, z),
                "minecraft:air",
                "minecraft",
                Map.of(),
                false, true, true, false, true, false, false, 0.0f, 15, 0, 15,
                List.of(), List.of(), FluidStateSummary.ofEmpty(), null, true, null,
                new ChunkLocationSummary(x >> 4, z >> 4, true),
                PerceptionMetadata.verified(getDimension(), "MOCK")
            );
        }
    }

    @Override
    public PerceptionPayloads.RegionScanResponse scanRegion(PerceptionPayloads.RegionScanRequest request) {
        if (Math.abs(request.minX()) > 10000 || Math.abs(request.maxX()) > 10000) {
            return new PerceptionPayloads.RegionScanResponse(
                0, 0, false, false, 0, List.of(),
                PerceptionMetadata.notLoaded(getDimension(), "Region intersects unloaded chunks")
            );
        }

        List<BlockInspectionSummary> results = new ArrayList<>();
        int totalScanned = 0;
        int skipped = 0;
        int limit = request.limit() > 0 ? request.limit() : 1024;
        int offset = request.offset();

        for (int y = request.minY(); y <= request.maxY(); y++) {
            for (int z = request.minZ(); z <= request.maxZ(); z++) {
                for (int x = request.minX(); x <= request.maxX(); x++) {
                    totalScanned++;
                    BlockInspectionSummary block = inspectBlock(x, y, z);
                    if (!request.includeAir() && block.air()) {
                        continue;
                    }
                    if (request.filterBlockIds() != null && !request.filterBlockIds().isEmpty() && !request.filterBlockIds().contains(block.blockId())) {
                        continue;
                    }

                    if (skipped < offset) {
                        skipped++;
                        continue;
                    }

                    if (results.size() < limit) {
                        results.add(block);
                    }
                }
            }
        }

        boolean hasMore = (skipped + results.size()) < totalScanned;
        int nextOffset = offset + results.size();
        return new PerceptionPayloads.RegionScanResponse(
            totalScanned, results.size(), results.size() >= limit, hasMore, nextOffset, results,
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public PerceptionPayloads.BlockSearchResponse searchBlocks(PerceptionPayloads.BlockSearchRequest request) {
        List<BlockInspectionSummary> matches = new ArrayList<>();
        int ox = request.originX();
        int oy = request.originY();
        int oz = request.originZ();
        int r = request.radius();
        int limit = request.limit() > 0 ? request.limit() : 64;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int bx = ox + dx;
                    int by = oy + dy;
                    int bz = oz + dz;
                    BlockInspectionSummary b = inspectBlock(bx, by, bz);
                    boolean match = false;
                    if (request.blockId() != null && request.blockId().equalsIgnoreCase(b.blockId())) {
                        match = true;
                    } else if (request.blockIds() != null && request.blockIds().contains(b.blockId())) {
                        match = true;
                    }
                    if (match) {
                        matches.add(b);
                        if (matches.size() >= limit) break;
                    }
                }
                if (matches.size() >= limit) break;
            }
            if (matches.size() >= limit) break;
        }

        return new PerceptionPayloads.BlockSearchResponse(
            matches.size(), matches, PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public PerceptionPayloads.BlockWatchResponse watchBlock(PerceptionPayloads.BlockWatchRequest request) {
        String key = request.x() + ":" + request.y() + ":" + request.z();
        BlockInspectionSummary current = inspectBlock(request.x(), request.y(), request.z());
        String action = request.action() != null ? request.action().toUpperCase() : "CHECK";

        if ("REGISTER".equals(action)) {
            mockWatchedBlocks.put(key, current.blockId());
            return new PerceptionPayloads.BlockWatchResponse(
                request.x(), request.y(), request.z(), false, current.blockId(), current.blockId(), current,
                PerceptionMetadata.verified(getDimension(), "MOCK")
            );
        } else if ("UNREGISTER".equals(action)) {
            String prev = mockWatchedBlocks.remove(key);
            return new PerceptionPayloads.BlockWatchResponse(
                request.x(), request.y(), request.z(), false, prev, current.blockId(), current,
                PerceptionMetadata.verified(getDimension(), "MOCK")
            );
        } else {
            String prev = mockWatchedBlocks.getOrDefault(key, current.blockId());
            boolean hasChanged = !prev.equals(current.blockId());
            return new PerceptionPayloads.BlockWatchResponse(
                request.x(), request.y(), request.z(), hasChanged, prev, current.blockId(), current,
                PerceptionMetadata.verified(getDimension(), "MOCK")
            );
        }
    }

    @Override
    public ContainerInspectionSummary inspectContainer(int x, int y, int z) {
        return inspectContainer(x, y, z, null, false);
    }

    @Override
    public ContainerInspectionSummary inspectContainer(int x, int y, int z, String side, boolean includeNbt) {
        String key = x + ":" + y + ":" + z;
        ContainerInspectionSummary c = mockContainers.get(key);
        if (c != null) {
            if ("BLOCK_ENTITY_ONLY".equals(c.storageSource())) {
                return ContainerInspectionSummary.notAccessible(new Position3D(x, y, z), getDimension(), "No container or Transfer API storage at position");
            }
            String resolvedSide = c.storageSide();
            if (side != null && !side.isBlank() && "FABRIC_TRANSFER_API".equals(c.storageSource())) {
                resolvedSide = side.trim().toLowerCase(Locale.ROOT);
            }
            return new ContainerInspectionSummary(
                c.position(),
                c.blockEntityType(),
                c.customName(),
                c.size(),
                c.slots(),
                c.cookTime(),
                c.cookTimeTotal(),
                c.burnTime(),
                c.fuelTime(),
                c.energyStored(),
                c.energyMax(),
                c.fluids(),
                c.metadata(),
                includeNbt ? c.nbtSnbt() : null,
                includeNbt ? c.nbtJson() : null,
                c.storageSource(),
                resolvedSide
            );
        }
        return ContainerInspectionSummary.notAccessible(new Position3D(x, y, z), getDimension(), "No container block entity at position");
    }

    @Override
    public ContainerInspectionSummary inspectBlockEntity(int x, int y, int z) {
        return inspectBlockEntity(x, y, z, null);
    }

    @Override
    public ContainerInspectionSummary inspectBlockEntity(int x, int y, int z, String side) {
        String key = x + ":" + y + ":" + z;
        ContainerInspectionSummary c = mockContainers.get(key);
        if (c != null) {
            String resolvedSide = c.storageSide();
            if (side != null && !side.isBlank() && "FABRIC_TRANSFER_API".equals(c.storageSource())) {
                resolvedSide = side.trim().toLowerCase(Locale.ROOT);
            }
            return new ContainerInspectionSummary(
                c.position(),
                c.blockEntityType(),
                c.customName(),
                c.size(),
                c.slots(),
                c.cookTime(),
                c.cookTimeTotal(),
                c.burnTime(),
                c.fuelTime(),
                c.energyStored(),
                c.energyMax(),
                c.fluids(),
                c.metadata(),
                c.nbtSnbt(),
                c.nbtJson(),
                c.storageSource(),
                resolvedSide
            );
        }
        return ContainerInspectionSummary.notAccessible(new Position3D(x, y, z), getDimension(), "No block entity at position");
    }

    @Override
    public PerceptionPayloads.EntityScanResponse scanEntities(PerceptionPayloads.EntityScanRequest request) {
        double ox = request.originX() != null ? request.originX() : this.posX;
        double oy = request.originY() != null ? request.originY() : this.posY;
        double oz = request.originZ() != null ? request.originZ() : this.posZ;
        double r = request.radius() != null ? request.radius() : 32.0;
        int limit = request.limit() != null && request.limit() > 0 ? request.limit() : 64;

        List<EntityInspectionSummary> matched = new ArrayList<>();
        for (EntityInspectionSummary ent : mockEntities.values()) {
            double dx = ent.position().x() - ox;
            double dy = ent.position().y() - oy;
            double dz = ent.position().z() - oz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist <= r) {
                if (request.category() != null && !request.category().equalsIgnoreCase(ent.category())) {
                    continue;
                }
                if (request.entityType() != null && !request.entityType().equalsIgnoreCase(ent.entityType())) {
                    continue;
                }
                matched.add(ent);
                if (matched.size() >= limit) break;
            }
        }

        return new PerceptionPayloads.EntityScanResponse(
            matched.size(), matched, PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public EntityInspectionSummary inspectEntity(String uuid) {
        return mockEntities.get(uuid);
    }

    @Override
    public PerceptionPayloads.EntityTrackResponse trackEntity(PerceptionPayloads.EntityTrackRequest request) {
        EntityInspectionSummary ent = mockEntities.get(request.uuid());
        if (ent == null) {
            return new PerceptionPayloads.EntityTrackResponse(
                request.uuid(), false, false, null, null, 0.0, null,
                PerceptionMetadata.verified(getDimension(), "MOCK")
            );
        }
        double dx = ent.position().x() - this.posX;
        double dy = ent.position().y() - this.posY;
        double dz = ent.position().z() - this.posZ;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        return new PerceptionPayloads.EntityTrackResponse(
            request.uuid(), true, ent.isAlive(), ent.position(), ent.velocity(), dist, ent,
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public PerceptionPayloads.SpatialQueryResponse querySpatial(PerceptionPayloads.SpatialQueryRequest request) {
        int r = request.radius();
        int solidCount = 0;
        int airCount = 0;
        int hazardCount = 0;
        List<NavigationNodeSummary> nodes = new ArrayList<>();

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int bx = request.originX() + dx;
                int bz = request.originZ() + dz;
                for (int dy = -1; dy <= 2; dy++) {
                    int by = request.originY() + dy;
                    BlockInspectionSummary b = inspectBlock(bx, by, bz);
                    if (b.solid()) solidCount++;
                    else if (b.air()) airCount++;
                    if (b.blockId().contains("lava") || b.blockId().contains("fire")) hazardCount++;
                }

                if (request.checkWalkable()) {
                    BlockInspectionSummary floor = inspectBlock(bx, request.originY() - 1, bz);
                    BlockInspectionSummary feet = inspectBlock(bx, request.originY(), bz);
                    BlockInspectionSummary head = inspectBlock(bx, request.originY() + 1, bz);
                    boolean walkable = floor.solid() && !feet.solid() && !head.solid();
                    nodes.add(new NavigationNodeSummary(
                        new Position3D(bx, request.originY(), bz),
                        walkable,
                        feet.blockId().contains("lava"),
                        feet.blockId().contains("lava") ? "LAVA" : "NONE",
                        floor.solid(),
                        2.0,
                        feet.blockId().contains("stairs"),
                        feet.blockId().contains("slab"),
                        false,
                        feet.blockId().contains("door") && "true".equals(feet.properties().get("open")),
                        feet.liquid()
                    ));
                }
            }
        }

        return new PerceptionPayloads.SpatialQueryResponse(
            new Position3D(request.originX(), request.originY(), request.originZ()),
            r, solidCount, airCount, hazardCount, nodes,
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public RaycastInspectionSummary queryRaycast(PerceptionPayloads.RaycastRequest request) {
        Position3D origin = request.origin() != null ? request.origin() : new Position3D(this.posX, this.posY + 1.62, this.posZ);
        double maxDist = request.maxDistance() != null ? request.maxDistance() : 20.0;

        // Calculate direction vector from angles if direction not specified
        double dx, dy, dz;
        if (request.direction() != null) {
            dx = request.direction().x();
            dy = request.direction().y();
            dz = request.direction().z();
        } else {
            double yawRad = Math.toRadians(this.yaw);
            double pitchRad = Math.toRadians(this.pitch);
            dx = -Math.sin(yawRad) * Math.cos(pitchRad);
            dy = -Math.sin(pitchRad);
            dz = Math.cos(yawRad) * Math.cos(pitchRad);
        }
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len > 0) {
            dx /= len; dy /= len; dz /= len;
        }

        // Step through raycast
        double step = 0.25;
        for (double d = 0.5; d <= maxDist; d += step) {
            double cx = origin.x() + dx * d;
            double cy = origin.y() + dy * d;
            double cz = origin.z() + dz * d;

            // Check entities
            if (Boolean.TRUE.equals(request.includeEntities()) || request.includeEntities() == null) {
                for (EntityInspectionSummary ent : mockEntities.values()) {
                    BoundingBoxSummary bb = ent.boundingBox();
                    if (bb != null && cx >= bb.minX() && cx <= bb.maxX() && cy >= bb.minY() && cy <= bb.maxY() && cz >= bb.minZ() && cz <= bb.maxZ()) {
                        return new RaycastInspectionSummary(
                            "ENTITY", new Position3D(cx, cy, cz), d, "NORTH", null, null, ent, false, List.of(),
                            PerceptionMetadata.verified(getDimension(), "MOCK")
                        );
                    }
                }
            }

            int bx = (int) Math.floor(cx);
            int by = (int) Math.floor(cy);
            int bz = (int) Math.floor(cz);
            BlockInspectionSummary block = inspectBlock(bx, by, bz);
            if (block.solid() || (Boolean.TRUE.equals(request.includeFluids()) && block.liquid())) {
                return new RaycastInspectionSummary(
                    "BLOCK", new Position3D(cx, cy, cz), d, "UP", new Position3D(bx, by, bz), block, null, false, List.of(),
                    PerceptionMetadata.verified(getDimension(), "MOCK")
                );
            }
        }

        return RaycastInspectionSummary.miss(new Position3D(origin.x() + dx * maxDist, origin.y() + dy * maxDist, origin.z() + dz * maxDist), maxDist, getDimension());
    }

    @Override
    public PlayerPerceptionSummary getPlayerPerception() {
        double yawRad = Math.toRadians(this.yaw);
        double pitchRad = Math.toRadians(this.pitch);
        double dx = -Math.sin(yawRad) * Math.cos(pitchRad);
        double dy = -Math.sin(pitchRad);
        double dz = Math.cos(yawRad) * Math.cos(pitchRad);

        RaycastInspectionSummary crosshair = queryRaycast(new PerceptionPayloads.RaycastRequest(
            new Position3D(this.posX, this.posY + 1.62, this.posZ),
            new Position3D(dx, dy, dz),
            20.0, false, true
        ));

        return new PlayerPerceptionSummary(
            new Position3D(this.posX, this.posY, this.posZ),
            new Position3D(this.posX, this.posY + 1.62, this.posZ),
            new Position3D(this.posX, this.posY + 1.62, this.posZ),
            new Rotation2D(this.yaw, this.pitch),
            new Position3D(dx, dy, dz),
            0.6, 1.8,
            4.5, 3.0,
            true, false, false, false, false, this.fallFlying, false, false,
            false, false,
            new Position3D(this.velX, this.velY, this.velZ),
            Math.sqrt(this.velX * this.velX + this.velZ * this.velZ),
            this.velY,
            crosshair,
            List.of(),
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public NavigationPathSummary inspectNavigation(PerceptionPayloads.NavigationRequest request) {
        Position3D start = request.start() != null ? request.start() : new Position3D(this.posX, this.posY, this.posZ);
        Position3D dest = request.destination();
        if (dest == null) {
            return NavigationPathSummary.notFound(start, dest, getDimension(), "Destination cannot be null");
        }

        List<Position3D> waypoints = new ArrayList<>();
        waypoints.add(start);

        // Simple mock direct interpolation with obstacle avoidance
        double dx = dest.x() - start.x();
        double dz = dest.z() - start.z();
        double dist = Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(dist));
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double wx = Math.round(start.x() + dx * t);
            double wz = Math.round(start.z() + dz * t);
            double wy = start.y();
            // Check if blocked
            BlockInspectionSummary blk = inspectBlock((int) wx, (int) wy, (int) wz);
            if (blk.solid() && !blk.blockId().contains("stairs")) {
                wy += 1.0; // Step up
            }
            waypoints.add(new Position3D(wx, wy, wz));
        }

        return new NavigationPathSummary(
            start, dest, true, waypoints, List.of(), dist, false, false, false, waypoints.size(),
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public ObservationSnapshotSummary createObservationSnapshot(PerceptionPayloads.ObservationSnapshotRequest request) {
        String id = request.customId() != null ? request.customId() : "snapshot_" + System.currentTimeMillis();
        BoundingBoxSummary bb = new BoundingBoxSummary(request.minX(), request.minY(), request.minZ(), request.maxX(), request.maxY(), request.maxZ());

        PerceptionPayloads.RegionScanResponse scan = scanRegion(new PerceptionPayloads.RegionScanRequest(
            request.minX(), request.minY(), request.minZ(), request.maxX(), request.maxY(), request.maxZ(),
            false, null, 0, 4096
        ));

        PerceptionPayloads.EntityScanResponse entScan = scanEntities(new PerceptionPayloads.EntityScanRequest(
            (request.minX() + request.maxX()) / 2.0,
            (request.minY() + request.maxY()) / 2.0,
            (request.minZ() + request.maxZ()) / 2.0,
            64.0, null, null, 100
        ));

        String hash = "hash_" + scan.blocks().size() + "_" + entScan.entities().size();
        ObservationSnapshotSummary snap = new ObservationSnapshotSummary(
            id, System.currentTimeMillis(), getDimension(), bb, scan.blocks().size(), entScan.entities().size(),
            scan.blocks(), entScan.entities(), hash, PerceptionMetadata.verified(getDimension(), "MOCK")
        );
        mockSnapshots.put(id, snap);
        return snap;
    }

    @Override
    public ObservationDiffSummary diffObservationSnapshots(PerceptionPayloads.ObservationDiffRequest request) {
        ObservationSnapshotSummary base = request.baseSnapshotId() != null ? mockSnapshots.get(request.baseSnapshotId()) : null;
        ObservationSnapshotSummary target = request.targetSnapshotId() != null ? mockSnapshots.get(request.targetSnapshotId()) : null;

        if (base == null) {
            return new ObservationDiffSummary(
                request.baseSnapshotId(), request.targetSnapshotId(), System.currentTimeMillis(),
                0, 0, 0, List.of(), 0, 0, List.of(),
                PerceptionMetadata.error("Base snapshot not found: " + request.baseSnapshotId())
            );
        }

        // If target is null, diff against current world
        List<BlockInspectionSummary> changedBlocks = new ArrayList<>();
        Map<String, BlockInspectionSummary> baseMap = new HashMap<>();
        for (BlockInspectionSummary b : base.blocks()) {
            baseMap.put(b.position().x() + ":" + b.position().y() + ":" + b.position().z(), b);
        }

        List<BlockInspectionSummary> targetBlocks = (target != null) ? target.blocks() :
            scanRegion(new PerceptionPayloads.RegionScanRequest(
                (int) base.boundingBox().minX(), (int) base.boundingBox().minY(), (int) base.boundingBox().minZ(),
                (int) base.boundingBox().maxX(), (int) base.boundingBox().maxY(), (int) base.boundingBox().maxZ(),
                false, null, 0, 4096
            )).blocks();

        int added = 0;
        int modified = 0;
        for (BlockInspectionSummary tb : targetBlocks) {
            String key = tb.position().x() + ":" + tb.position().y() + ":" + tb.position().z();
            BlockInspectionSummary bb = baseMap.remove(key);
            if (bb == null) {
                added++;
                changedBlocks.add(tb);
            } else if (!bb.blockId().equals(tb.blockId()) || !bb.properties().equals(tb.properties())) {
                modified++;
                changedBlocks.add(tb);
            }
        }
        int removed = baseMap.size();

        return new ObservationDiffSummary(
            base.snapshotId(), (target != null ? target.snapshotId() : "CURRENT_WORLD"),
            System.currentTimeMillis(),
            added, removed, modified, changedBlocks,
            0, 0, List.of(),
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    // Bridge 4.0 Mock Controllers & Storage
    private final DiagnosticsController diagnosticsController = new DiagnosticsController();
    private final InspectionController inspectionController = new InspectionController();
    private final ModInteractionTracer modTracer = new ModInteractionTracer(diagnosticsController.getEventBuffer());
    private final TestHarnessController testHarness = new TestHarnessController();
    private final TemporalSnapshotManager temporalManager = new TemporalSnapshotManager();
    private final Map<String, List<RegistryEntrySummary>> mockRegistries = new ConcurrentHashMap<>();
    private final Map<String, List<String>> mockTags = new ConcurrentHashMap<>();

    private void initMockDiagnosticsAndRegistries() {
        diagnosticsController.getEventBuffer().add(BridgeEventRecord.of(
            1, 100, "BLOCK_BREAK", List.of("minecraft:oak_log"),
            new Position3D(100, 64, -200), Map.of("tool", "minecraft:netherite_axe"), "trace_demo_1"
        ));
        diagnosticsController.getEventBuffer().add(BridgeEventRecord.of(
            2, 101, "ITEM_USE", List.of("minecraft:golden_apple"),
            new Position3D(100, 64, -199), Map.of("count", "1"), "trace_demo_2"
        ));
        diagnosticsController.getEventBuffer().add(BridgeEventRecord.of(
            3, 102, "ENTITY_DAMAGE", List.of("minecraft:zombie"),
            new Position3D(101, 64, -198), Map.of("amount", "8.0"), "trace_demo_1"
        ));
        diagnosticsController.getEventBuffer().add(BridgeEventRecord.of(
            4, 103, "STATUS_EFFECT", List.of("minecraft:regeneration"),
            new Position3D(100, 64, -199), Map.of("duration", "100"), "trace_demo_2"
        ));

        diagnosticsController.getPacketTracing().recordPacket(
            "SERVERBOUND", "minecraft:player_action", 12, "action=START_DESTROY_BLOCK,pos=100,64,-200", "minecraft:main", "trace_demo_1", 100
        );
        diagnosticsController.getPacketTracing().recordPacket(
            "CLIENTBOUND", "minecraft:block_update", 28, "block_state=minecraft:air,pos=100,64,-200", "minecraft:main", "trace_demo_1", 100
        );

        for (int i = 0; i < 20; i++) {
            diagnosticsController.getTickInspector().recordTick(TickTelemetryRecord.of(
                100 + i, 100 + i, 4.2 + (i % 3) * 0.5, 12.5 + (i % 5) * 1.0, 7, 3, 0,
                Map.of(), Map.of("minecraft:regeneration", 100 - i)
            ));
        }

        mockRegistries.put("minecraft:block", List.of(
            RegistryEntrySummary.of("minecraft:block", "minecraft:air", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:block", "minecraft:stone", "minecraft", false, List.of("#minecraft:base_stone_overworld")),
            RegistryEntrySummary.of("minecraft:block", "minecraft:oak_log", "minecraft", false, List.of("#minecraft:logs", "#minecraft:mineable/axe")),
            RegistryEntrySummary.of("minecraft:block", "minecraft:oak_stairs", "minecraft", false, List.of("#minecraft:stairs", "#minecraft:mineable/axe")),
            RegistryEntrySummary.of("minecraft:block", "minecraft:chest", "minecraft", false, List.of("#minecraft:mineable/axe")),
            RegistryEntrySummary.of("minecraft:block", "minecraft:furnace", "minecraft", false, List.of("#minecraft:mineable/pickaxe")),
            RegistryEntrySummary.of("minecraft:block", "techmod:quantum_generator", "techmod", false, List.of())
        ));
        mockRegistries.put("minecraft:item", List.of(
            RegistryEntrySummary.of("minecraft:item", "minecraft:diamond", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:item", "minecraft:netherite_axe", "minecraft", false, List.of("#minecraft:axes")),
            RegistryEntrySummary.of("minecraft:item", "minecraft:golden_apple", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:item", "techmod:wrench", "techmod", false, List.of())
        ));
        mockRegistries.put("minecraft:entity_type", List.of(
            RegistryEntrySummary.of("minecraft:entity_type", "minecraft:player", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:entity_type", "minecraft:zombie", "minecraft", false, List.of("#minecraft:undead")),
            RegistryEntrySummary.of("minecraft:entity_type", "minecraft:allay", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:entity_type", "minecraft:item", "minecraft", false, List.of())
        ));
        mockRegistries.put("minecraft:enchantment", List.of(
            RegistryEntrySummary.of("minecraft:enchantment", "minecraft:sharpness", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:enchantment", "minecraft:efficiency", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:enchantment", "minecraft:unbreaking", "minecraft", false, List.of())
        ));
        mockRegistries.put("minecraft:attribute", List.of(
            RegistryEntrySummary.of("minecraft:attribute", "minecraft:generic.attack_damage", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:attribute", "minecraft:generic.max_health", "minecraft", false, List.of())
        ));
        mockRegistries.put("minecraft:status_effect", List.of(
            RegistryEntrySummary.of("minecraft:status_effect", "minecraft:speed", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:status_effect", "minecraft:regeneration", "minecraft", false, List.of()),
            RegistryEntrySummary.of("minecraft:status_effect", "minecraft:strength", "minecraft", false, List.of())
        ));

        mockTags.put("minecraft:block/#minecraft:mineable/axe", List.of(
            "minecraft:oak_log", "minecraft:oak_stairs", "minecraft:chest"
        ));
        mockTags.put("minecraft:item/#minecraft:axes", List.of(
            "minecraft:wooden_axe", "minecraft:diamond_axe", "minecraft:netherite_axe"
        ));
    }

    @Override
    public DiagnosticsPayloads.EventsQueryResponse queryEvents(DiagnosticsPayloads.EventsQueryRequest request) {
        return diagnosticsController.queryEvents(request, getDimension());
    }

    @Override
    public DiagnosticsPayloads.PacketTraceResponse queryPackets(String direction, String typeFilter, Integer limit) {
        return diagnosticsController.queryPackets(direction, typeFilter, limit, getDimension());
    }

    @Override
    public DiagnosticsPayloads.PacketTraceConfig setPacketTracingEnabled(boolean enabled) {
        return diagnosticsController.setPacketTracingEnabled(enabled, getDimension());
    }

    @Override
    public DiagnosticsPayloads.TickDiagnosticsResponse getTickDiagnostics(Integer sampleCount) {
        return diagnosticsController.getTickDiagnostics(sampleCount, getDimension());
    }

    @Override
    public ItemStackInspectionSummary inspectItemStack(InspectionPayloads.ItemInspectRequest request) {
        PerceptionMetadata meta = PerceptionMetadata.verified(getDimension(), "MOCK");
        List<DataComponentSummary> comps = List.of(
            DataComponentSummary.of("minecraft:custom_name", "God Axe", Map.of()),
            DataComponentSummary.of("minecraft:damage", "10", Map.of("damage", "10")),
            DataComponentSummary.of("minecraft:max_damage", "2031", Map.of()),
            DataComponentSummary.of("minecraft:unbreakable", "true", Map.of()),
            DataComponentSummary.of("minecraft:enchantments", "sharpness:5,efficiency:5", Map.of()),
            DataComponentSummary.of("minecraft:custom_data", "{ModOrigin:\"TreeHarvester\",Energy:50000}", Map.of())
        );
        return new ItemStackInspectionSummary(
            "minecraft:netherite_axe",
            1,
            1,
            10,
            2031,
            "God Axe",
            List.of("Forged in Netherfire", "Unbreakable Blade"),
            true,
            comps,
            List.of(Map.of("attribute", "minecraft:generic.attack_damage", "amount", "9.0", "operation", "ADD_VALUE")),
            Map.of("minecraft:sharpness", 5, "minecraft:efficiency", 5),
            "{ModOrigin:\"TreeHarvester\",Energy:50000}",
            "EPIC",
            false,
            meta
        );
    }

    @Override
    public ItemStackDiffSummary diffItemStacks(InspectionPayloads.ItemDiffRequest request) {
        ItemStackInspectionSummary a = request != null && request.baseItem() != null ? request.baseItem() : inspectItemStack(null);
        ItemStackInspectionSummary b = request != null && request.targetItem() != null ? request.targetItem() : new ItemStackInspectionSummary(
            "minecraft:netherite_axe", 1, 1, 15, 2031, "God Axe", List.of("Forged in Netherfire"), true,
            List.of(DataComponentSummary.of("minecraft:damage", "15", Map.of())),
            List.of(), Map.of("minecraft:sharpness", 5), null, "EPIC", false, PerceptionMetadata.verified(getDimension(), "MOCK")
        );
        return inspectionController.diffItemStacks(a, b, getDimension());
    }

    @Override
    public RegistryInspectionResponse queryRegistry(InspectionPayloads.RegistryQueryRequest request) {
        String regId = request != null && request.registryId() != null ? request.registryId() : "minecraft:block";
        List<RegistryEntrySummary> all = mockRegistries.getOrDefault(regId, List.of());
        String nsFilter = request != null ? request.namespaceFilter() : null;
        String sFilter = request != null ? request.searchFilter() : null;
        List<RegistryEntrySummary> filtered = new ArrayList<>();
        for (RegistryEntrySummary e : all) {
            if (nsFilter != null && !nsFilter.isBlank() && !e.namespace().equalsIgnoreCase(nsFilter)) continue;
            if (sFilter != null && !sFilter.isBlank() && !e.entryId().toLowerCase().contains(sFilter.toLowerCase())) continue;
            filtered.add(e);
        }
        int offset = (request != null && request.offset() != null) ? Math.max(0, request.offset()) : 0;
        int limit = (request != null && request.limit() != null && request.limit() > 0) ? request.limit() : 50;
        int toIndex = Math.min(filtered.size(), offset + limit);
        List<RegistryEntrySummary> paged = (offset < filtered.size()) ? filtered.subList(offset, toIndex) : List.of();
        boolean hasMore = toIndex < filtered.size();
        return RegistryInspectionResponse.of(regId, filtered.size(), offset, limit, hasMore, paged,
            PerceptionMetadata.verified(getDimension(), "MOCK"));
    }

    @Override
    public TagInspectionResponse queryTag(InspectionPayloads.TagQueryRequest request) {
        String regId = request != null && request.registryId() != null ? request.registryId() : "minecraft:block";
        String tagId = request != null && request.tagId() != null ? request.tagId() : "minecraft:mineable/axe";
        String key = regId + "/#" + tagId;
        List<String> entries = mockTags.getOrDefault(key, List.of("minecraft:oak_log", "minecraft:oak_stairs"));
        return TagInspectionResponse.of(regId, tagId, entries, PerceptionMetadata.verified(getDimension(), "MOCK"));
    }

    @Override
    public ModInteractionReport beginModTrace(String traceId, String actionName, String heldItem, String targetBlock) {
        modTracer.beginTrace(traceId, actionName, heldItem, targetBlock, 100);
        return ModInteractionReport.of(
            traceId != null ? traceId : "trace_init", actionName != null ? actionName : "ACTION",
            100, 100, 0.0, targetBlock, heldItem, List.of("#minecraft:mineable/axe"),
            List.of(), List.of(), List.of("minecraft"), "Tracing initialized", "ARMED",
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public ModInteractionReport endModTrace(String traceId, List<String> worldChanges, List<String> toolTags) {
        return modTracer.endTrace(traceId, 105, worldChanges, toolTags, getDimension());
    }

    @Override
    public TestFixturePayloads.TestFixtureResult setupTestFixture(TestFixturePayloads.TestFixtureSetupRequest request) {
        String fId = request != null && request.fixtureId() != null ? request.fixtureId() : "fix_" + System.currentTimeMillis();
        if (request != null && request.playerHealth() != null) {
            this.health = request.playerHealth().floatValue();
        }
        if (request != null && request.playerHunger() != null) {
            this.foodLevel = request.playerHunger();
        }
        testHarness.recordActiveFixture(fId, List.of(new Position3D(100, 64, -200)), List.of());
        return new TestFixturePayloads.TestFixtureResult(
            fId, true, "Fixture applied successfully in mock environment",
            List.of(), List.of(new Position3D(100, 64, -200)),
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public TestFixturePayloads.TestFixtureResult cleanupTestFixture(TestFixturePayloads.TestFixtureCleanupRequest request) {
        String fId = request != null && request.fixtureId() != null ? request.fixtureId() : "default";
        testHarness.removeActiveFixture(fId);
        this.health = 20.0f;
        this.foodLevel = 20;
        return new TestFixturePayloads.TestFixtureResult(
            fId, true, "Fixture cleaned up successfully", List.of(), List.of(),
            PerceptionMetadata.verified(getDimension(), "MOCK")
        );
    }

    @Override
    public AssertionPayloads.AssertionResult evaluateAssertion(AssertionPayloads.AssertionRequest request) {
        String tgt = request != null && request.target() != null ? request.target().toLowerCase().trim() : "";
        String actual = String.valueOf(this.health);
        if ("hunger".equals(tgt) || "player.hunger".equals(tgt)) {
            actual = String.valueOf(this.foodLevel);
        } else if ("held_item".equals(tgt) || "player.held_item".equals(tgt)) {
            actual = mainHand.itemId();
        }
        return testHarness.evaluateAssertion(request, actual, 105, getDimension());
    }

    // --- Bridge 5.0 Mock Implementations (guiAct, Checkpoints, TickControl, MixinInspector, LiveErrors) ---

    private record MockCheckpointData(
        WorldCheckpointSummary summary,
        Map<String, BlockInspectionSummary> blocks,
        Map<String, ContainerInspectionSummary> containers,
        float health,
        int foodLevel,
        double posX,
        double posY,
        double posZ,
        ItemStackSummary mainHand,
        ItemStackSummary offHand,
        List<ItemStackSummary> mainInventory
    ) {}

    private final Map<String, MockCheckpointData> mockCheckpoints = new ConcurrentHashMap<>();
    private volatile boolean mockTickFrozen = false;
    private volatile boolean mockTickSprinting = false;
    private volatile float mockTickRate = 20.0f;
    private volatile long mockWorldTime = 1000L;

    @Override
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
        if (!guiActive) {
            return GuiActResult.failed(selector, "No active GUI screen open.");
        }
        if (selector == null || selector.isBlank()) {
            return GuiActResult.failed(selector, "Selector cannot be empty.");
        }
        String sel = selector.trim();
        String lower = sel.toLowerCase(Locale.ROOT);
        String screenBefore = mockScreenClass != null ? mockScreenClass : "";

        if (lower.startsWith("tooltip~=")) {
            String needle = sel.substring("tooltip~=".length()).trim().toLowerCase(Locale.ROOT);
            for (GuiWidgetSummary w : mockGuiWidgets) {
                if (w.tooltip() != null && w.tooltip().toLowerCase(Locale.ROOT).contains(needle)) {
                    double cx = w.x() + w.width() / 2.0;
                    double cy = w.y() + w.height() / 2.0;
                    guiMouseInteract(cx, cy, button, action, scrollDelta, horizontalDelta, shift, ctrl);
                    return new GuiActResult(true, selector, "widget", cx, cy, true, screenBefore, screenBefore, mockScreenType, w.tooltip(), w.tooltip(), List.of(), null);
                }
            }
            return GuiActResult.failed(selector, "No widget matching tooltip: " + needle);
        }
        if (lower.startsWith("text~=")) {
            String needle = sel.substring("text~=".length()).trim().toLowerCase(Locale.ROOT);
            for (GuiWidgetSummary w : mockGuiWidgets) {
                if (w.text() != null && w.text().toLowerCase(Locale.ROOT).contains(needle)) {
                    double cx = w.x() + w.width() / 2.0;
                    double cy = w.y() + w.height() / 2.0;
                    guiMouseInteract(cx, cy, button, action, scrollDelta, horizontalDelta, shift, ctrl);
                    return new GuiActResult(true, selector, "widget", cx, cy, true, screenBefore, screenBefore, mockScreenType, w.tooltip(), w.tooltip(), List.of(), null);
                }
            }
            return GuiActResult.failed(selector, "No widget matching text: " + needle);
        }
        if (lower.startsWith("widget:index=")) {
            int idx = Integer.parseInt(sel.substring("widget:index=".length()).trim());
            for (GuiWidgetSummary w : mockGuiWidgets) {
                if (w.index() == idx) {
                    double cx = w.x() + w.width() / 2.0;
                    double cy = w.y() + w.height() / 2.0;
                    guiMouseInteract(cx, cy, button, action, scrollDelta, horizontalDelta, shift, ctrl);
                    return new GuiActResult(true, selector, "widget", cx, cy, true, screenBefore, screenBefore, mockScreenType, w.tooltip(), w.tooltip(), List.of(), null);
                }
            }
            return GuiActResult.failed(selector, "No widget at index " + idx);
        }
        if (lower.startsWith("slot:item=") || lower.startsWith("slot:")) {
            GuiSlotSummary targetSlot = null;
            if (lower.startsWith("slot:item=")) {
                String itemNeedle = sel.substring("slot:item=".length()).trim().toLowerCase(Locale.ROOT);
                for (GuiSlotSummary s : mockGuiSlots) {
                    if (s.item() != null && !s.item().isEmpty() && s.item().itemId().toLowerCase(Locale.ROOT).contains(itemNeedle)) {
                        targetSlot = s;
                        break;
                    }
                }
            } else {
                int slotId = Integer.parseInt(sel.substring("slot:".length()).trim());
                for (GuiSlotSummary s : mockGuiSlots) {
                    if (s.slotId() == slotId) {
                        targetSlot = s;
                        break;
                    }
                }
            }
            if (targetSlot == null) {
                return GuiActResult.failed(selector, "No slot matching " + selector);
            }
            double sx = 125.0 + targetSlot.x() + 8.0;
            double sy = 37.0 + targetSlot.y() + 8.0;
            List<Map<String, Object>> deltas = new ArrayList<>();
            if (shift && targetSlot.item() != null && !targetSlot.item().isEmpty()) {
                int fromId = targetSlot.slotId();
                int toId = fromId == 0 ? 9 : 0;
                ItemStackSummary movedItem = targetSlot.item();
                int fromIdx = mockGuiSlots.indexOf(targetSlot);
                if (fromIdx >= 0) {
                    mockGuiSlots.set(fromIdx, new GuiSlotSummary(fromId, targetSlot.x(), targetSlot.y(), ItemStackSummary.empty()));
                }
                for (int j = 0; j < mockGuiSlots.size(); j++) {
                    if (mockGuiSlots.get(j).slotId() == toId) {
                        GuiSlotSummary dest = mockGuiSlots.get(j);
                        mockGuiSlots.set(j, new GuiSlotSummary(toId, dest.x(), dest.y(), movedItem));
                        break;
                    }
                }
                deltas.add(Map.of("slot_id", fromId, "before_item", movedItem.itemId(), "before_count", movedItem.count(), "after_item", "minecraft:air", "after_count", 0));
                deltas.add(Map.of("slot_id", toId, "before_item", "minecraft:air", "before_count", 0, "after_item", movedItem.itemId(), "after_count", movedItem.count()));
            }
            return new GuiActResult(true, selector, "slot", sx, sy, true, screenBefore, screenBefore, mockScreenType, null, null, deltas, null);
        }
        return GuiActResult.failed(selector, "Unsupported selector syntax: " + selector);
    }

    @Override
    public WorldCheckpointSummary createWorldCheckpoint(
        String checkpointId,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        boolean includePlayer
    ) {
        String id = (checkpointId == null || checkpointId.isBlank()) ? "cp_" + System.currentTimeMillis() : checkpointId.trim();
        Map<String, BlockInspectionSummary> snapBlocks = new LinkedHashMap<>();
        Map<String, ContainerInspectionSummary> snapContainers = new LinkedHashMap<>();
        int count = 0;
        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    String key = x + ":" + y + ":" + z;
                    count++;
                    if (mockBlocks.containsKey(key)) {
                        snapBlocks.put(key, mockBlocks.get(key));
                    }
                    if (mockContainers.containsKey(key)) {
                        snapContainers.put(key, mockContainers.get(key));
                    }
                }
            }
        }
        WorldCheckpointSummary summary = new WorldCheckpointSummary(
            id,
            new Position3D(minX, minY, minZ),
            new Position3D(maxX, maxY, maxZ),
            count,
            snapContainers.size(),
            includePlayer,
            mockWorldTime,
            System.currentTimeMillis(),
            true,
            null
        );
        mockCheckpoints.put(id, new MockCheckpointData(
            summary,
            snapBlocks,
            snapContainers,
            health,
            foodLevel,
            posX,
            posY,
            posZ,
            mainHand,
            offHand,
            new ArrayList<>(mainInventory)
        ));
        return summary;
    }

    @Override
    public WorldRollbackResult rollbackWorldCheckpoint(String checkpointId) {
        long startNs = System.nanoTime();
        MockCheckpointData cp = mockCheckpoints.get(checkpointId);
        if (cp == null) {
            return WorldRollbackResult.failed(checkpointId, "Checkpoint not found: " + checkpointId);
        }
        WorldCheckpointSummary s = cp.summary();
        int restoredBlocks = 0;
        for (int x = (int) s.minPos().x(); x <= (int) s.maxPos().x(); x++) {
            for (int y = (int) s.minPos().y(); y <= (int) s.maxPos().y(); y++) {
                for (int z = (int) s.minPos().z(); z <= (int) s.maxPos().z(); z++) {
                    String key = x + ":" + y + ":" + z;
                    BlockInspectionSummary origBlock = cp.blocks().get(key);
                    if (origBlock != null) {
                        mockBlocks.put(key, origBlock);
                    } else {
                        mockBlocks.remove(key);
                    }
                    ContainerInspectionSummary origCont = cp.containers().get(key);
                    if (origCont != null) {
                        mockContainers.put(key, origCont);
                    } else {
                        mockContainers.remove(key);
                    }
                    restoredBlocks++;
                }
            }
        }
        if (s.includesPlayer()) {
            this.health = cp.health();
            this.foodLevel = cp.foodLevel();
            this.posX = cp.posX();
            this.posY = cp.posY();
            this.posZ = cp.posZ();
            this.mainHand = cp.mainHand();
            this.offHand = cp.offHand();
            this.mainInventory.clear();
            this.mainInventory.addAll(cp.mainInventory());
        }
        long ms = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        return new WorldRollbackResult(true, checkpointId, restoredBlocks, cp.containers().size(), s.includesPlayer(), 0, ms, null);
    }

    @Override
    public List<WorldCheckpointSummary> listWorldCheckpoints() {
        List<WorldCheckpointSummary> list = new ArrayList<>();
        for (MockCheckpointData cp : mockCheckpoints.values()) {
            list.add(cp.summary());
        }
        return list;
    }

    @Override
    public TickControlResult controlTicks(String action, int ticks, float rate, boolean wait) {
        String act = action != null && !action.isBlank() ? action.trim().toUpperCase(Locale.ROOT) : "STATUS";
        int advanced = 0;
        switch (act) {
            case "FREEZE" -> this.mockTickFrozen = true;
            case "UNFREEZE" -> {
                this.mockTickFrozen = false;
                this.mockTickSprinting = false;
            }
            case "STEP" -> {
                int stepCount = Math.max(1, ticks);
                this.mockWorldTime += stepCount;
                advanced = stepCount;
            }
            case "SPRINT" -> {
                int sprintCount = Math.max(1, ticks);
                this.mockWorldTime += sprintCount;
                advanced = sprintCount;
                this.mockTickSprinting = !wait;
            }
            case "RATE" -> this.mockTickRate = Math.max(1.0f, rate);
            case "STATUS" -> {}
            default -> {
                return TickControlResult.failed(act, "Unsupported tick action: " + act);
            }
        }
        return new TickControlResult(
            true,
            act,
            mockTickFrozen,
            false,
            mockTickSprinting,
            mockTickRate,
            mockWorldTime,
            advanced,
            "Tick action " + act + " applied",
            null
        );
    }

    @Override
    public MixinInspectionPayloads.MixinInspectionResponse inspectMixins(String targetClass, String modIdFilter) {
        String target = (targetClass != null && !targetClass.isBlank()) ? targetClass.trim() : "HandledScreen";
        List<MixinInspectionPayloads.AppliedMixinInfo> all = List.of(
            new MixinInspectionPayloads.AppliedMixinInfo(
                "net.engineeringbridge.mixin.HandledScreenAccessor",
                "HandledScreenAccessor",
                "minecraft_bridge.mixins.json",
                "minecraft_bridge",
                1000,
                "DEFAULT",
                List.of("net/minecraft/client/gui/screen/ingame/HandledScreen")
            ),
            new MixinInspectionPayloads.AppliedMixinInfo(
                "net.engineeringbridge.mixin.InputUtilModifierMixin",
                "InputUtilModifierMixin",
                "minecraft_bridge.mixins.json",
                "minecraft_bridge",
                1000,
                "DEFAULT",
                List.of("net/minecraft/client/util/InputUtil")
            ),
            new MixinInspectionPayloads.AppliedMixinInfo(
                "net.engineeringbridge.mixin.FrametimeRenderMixin",
                "FrametimeRenderMixin",
                "minecraft_bridge.mixins.json",
                "minecraft_bridge",
                1000,
                "DEFAULT",
                List.of("net/minecraft/client/MinecraftClient")
            ),
            new MixinInspectionPayloads.AppliedMixinInfo(
                "net.engineeringbridge.mixin.ClientConnectionPacketMixin",
                "ClientConnectionPacketMixin",
                "minecraft_bridge.mixins.json",
                "minecraft_bridge",
                1000,
                "DEFAULT",
                List.of("net/minecraft/network/ClientConnection")
            )
        );
        List<MixinInspectionPayloads.AppliedMixinInfo> filtered = new ArrayList<>();
        for (MixinInspectionPayloads.AppliedMixinInfo info : all) {
            boolean targetMatch = target.equals("*")
                || info.targets().stream().anyMatch(t -> t.toLowerCase(Locale.ROOT).contains(target.toLowerCase(Locale.ROOT)));
            boolean modMatch = modIdFilter == null || modIdFilter.isBlank()
                || modIdFilter.equalsIgnoreCase(info.ownerModId());
            if (targetMatch && modMatch) {
                filtered.add(info);
            }
        }
        return new MixinInspectionPayloads.MixinInspectionResponse(
            target,
            target,
            filtered.size(),
            filtered,
            null
        );
    }

    @Override
    public List<LiveErrorRingBuffer.CapturedError> queryLiveErrors(long sinceId, int limit) {
        return BridgeRuntimeHooks.getErrorBuffer().query(sinceId, limit);
    }

    @Override
    public TemporalStateSnapshot captureTemporalSnapshot(String snapshotId) {
        String sId = snapshotId != null ? snapshotId : "snap_" + System.currentTimeMillis();
        List<ContainerSlotSummary> invSlots = new ArrayList<>();
        for (int i = 0; i < mainInventory.size(); i++) {
            ItemStackSummary it = mainInventory.get(i);
            invSlots.add(new ContainerSlotSummary(i, it.itemId(), it.count(), 64, it.customName(), List.of(), Map.of()));
        }
        TemporalStateSnapshot snap = TemporalStateSnapshot.of(
            sId, 105, getPlayerPerception(), invSlots, new ArrayList<>(mockEntities.values()), "Mock Screen", Map.of("fps", "190"), getDimension()
        );
        temporalManager.record(snap);
        return snap;
    }

    @Override
    public TemporalHistoryResponse getTemporalHistory(Long sinceTick, Integer limit) {
        if (temporalManager.getTimeline(sinceTick, limit, getDimension()).snapshotsCount() == 0) {
            captureTemporalSnapshot("baseline_01");
            captureTemporalSnapshot("baseline_02");
        }
        return temporalManager.getTimeline(sinceTick, limit, getDimension());
    }

    // --- Bridge 5.1 Live Creative Studio Mock Implementations ---

    private final Map<String, String> mockShaderOptions = new ConcurrentHashMap<>(
        Map.of("SHADOW_RES", "1024", "BLOOM", "true", "TONEMAP", "ACES")
    );
    private volatile String mockStudioStoredError = null;
    private volatile List<StudioPayloads.ShaderErrorDetail> mockStudioParsedErrors = List.of();
    private final Set<String> mockEnabledResourcePacks = ConcurrentHashMap.newKeySet();
    private final Set<String> mockAvailableResourcePacks = ConcurrentHashMap.newKeySet();
    private final Set<String> mockEnabledDataPacks = ConcurrentHashMap.newKeySet();
    private final Set<String> mockAvailableDataPacks = ConcurrentHashMap.newKeySet();

    private void ensureMockPacksInitialized() {
        if (mockAvailableResourcePacks.isEmpty()) {
            mockAvailableResourcePacks.addAll(List.of("vanilla", "fabric", "file/Studio_Test_RP"));
            mockEnabledResourcePacks.addAll(List.of("vanilla", "fabric"));
        }
        if (mockAvailableDataPacks.isEmpty()) {
            mockAvailableDataPacks.addAll(List.of("vanilla", "fabric", "file/studio_test_dp"));
            mockEnabledDataPacks.addAll(List.of("vanilla", "fabric"));
        }
    }

    @Override
    public StudioPayloads.ShaderStatusSummary getStudioShaderStatus() {
        boolean iris = true;
        boolean usingIris = this.shadersActive && this.mockStudioStoredError == null;
        String pipeCls = usingIris ? "IrisRenderingPipeline" : "VanillaRenderingPipeline";
        return new StudioPayloads.ShaderStatusSummary(
            iris,
            this.shadersActive,
            this.shaderPack,
            pipeCls,
            usingIris,
            false,
            "CUSTOM",
            new TreeMap<>(mockShaderOptions),
            List.of("Studio_Dev_Shader", "ComplementaryReimagined_r5.9.3.zip"),
            mockStudioStoredError,
            mockStudioParsedErrors
        );
    }

    @Override
    public StudioPayloads.ShaderReloadResult reloadStudioShader(
        String packName,
        Boolean enabled,
        Map<String, String> optionOverrides,
        boolean resetOptions
    ) {
        if (resetOptions) {
            mockShaderOptions.clear();
            mockShaderOptions.putAll(Map.of("SHADOW_RES", "1024", "BLOOM", "true", "TONEMAP", "ACES"));
        }
        Map<String, String> applied = new LinkedHashMap<>();
        if (optionOverrides != null && !optionOverrides.isEmpty()) {
            mockShaderOptions.putAll(optionOverrides);
            applied.putAll(optionOverrides);
        }

        if (packName != null) {
            String trimmed = packName.trim();
            if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("OFF") || trimmed.equalsIgnoreCase("NONE")) {
                this.shadersActive = false;
            } else {
                this.shaderPack = trimmed;
                this.shadersActive = enabled == null || enabled;
            }
        } else if (enabled != null) {
            this.shadersActive = enabled;
        }

        String lowerPack = this.shaderPack != null ? this.shaderPack.toLowerCase(Locale.ROOT) : "";
        boolean forceError = lowerPack.contains("broken")
            || "true".equalsIgnoreCase(mockShaderOptions.get("FORCE_COMPILE_ERROR"));

        if (this.shadersActive && forceError) {
            String rawErr = "Error compiling fragment shader /shaders/gbuffers_terrain.fsh\n"
                + "0(42) : error C1008: undefined variable \"brokenUniform\"";
            List<StudioPayloads.ShaderErrorDetail> parsed = GlslErrorParser.parse(List.of(rawErr));
            this.mockStudioStoredError = rawErr;
            this.mockStudioParsedErrors = parsed;
            return new StudioPayloads.ShaderReloadResult(
                false,
                this.shaderPack,
                18L,
                "VanillaRenderingPipeline",
                false,
                true,
                rawErr,
                parsed,
                List.of("[ERROR/Iris] Shader compilation failed; falling back to vanilla pipeline"),
                applied,
                rawErr
            );
        }

        this.mockStudioStoredError = null;
        this.mockStudioParsedErrors = List.of();
        boolean usingIris = this.shadersActive;
        return new StudioPayloads.ShaderReloadResult(
            true,
            this.shaderPack,
            12L,
            usingIris ? "IrisRenderingPipeline" : "VanillaRenderingPipeline",
            usingIris,
            false,
            null,
            List.of(),
            List.of(),
            applied,
            null
        );
    }

    @Override
    public StudioPayloads.PacksListSummary listStudioPacks() {
        ensureMockPacksInitialized();
        List<StudioPayloads.PackEntry> rps = new ArrayList<>();
        for (String id : mockAvailableResourcePacks) {
            rps.add(new StudioPayloads.PackEntry(id, id, mockEnabledResourcePacks.contains(id), "vanilla".equals(id), "RESOURCE"));
        }
        List<StudioPayloads.PackEntry> dps = new ArrayList<>();
        for (String id : mockAvailableDataPacks) {
            dps.add(new StudioPayloads.PackEntry(id, id, mockEnabledDataPacks.contains(id), "vanilla".equals(id), "DATA"));
        }
        rps.sort(Comparator.comparing(StudioPayloads.PackEntry::id));
        dps.sort(Comparator.comparing(StudioPayloads.PackEntry::id));
        return new StudioPayloads.PacksListSummary(rps, dps, "./resourcepacks", "./datapacks");
    }

    @Override
    public StudioPayloads.PackReloadResult applyStudioResourcePacks(
        List<String> enablePacks,
        List<String> disablePacks,
        boolean reload
    ) {
        ensureMockPacksInitialized();
        if (disablePacks != null) {
            for (String p : disablePacks) {
                if (!"vanilla".equals(p)) {
                    mockEnabledResourcePacks.remove(p);
                }
            }
        }
        if (enablePacks != null) {
            for (String p : enablePacks) {
                if (p != null && !p.isBlank()) {
                    mockAvailableResourcePacks.add(p);
                    mockEnabledResourcePacks.add(p);
                }
            }
        }
        List<String> enabledList = new ArrayList<>(mockEnabledResourcePacks);
        Collections.sort(enabledList);
        return new StudioPayloads.PackReloadResult(true, "RESOURCE", reload ? 14L : 1L, enabledList, List.of(), List.of(), null);
    }

    @Override
    public StudioPayloads.PackReloadResult reloadStudioDataPacks(
        List<String> enablePacks,
        List<String> disablePacks
    ) {
        ensureMockPacksInitialized();
        if (disablePacks != null) {
            for (String p : disablePacks) {
                if (!"vanilla".equals(p)) {
                    mockEnabledDataPacks.remove(p);
                }
            }
        }
        if (enablePacks != null) {
            for (String p : enablePacks) {
                if (p != null && !p.isBlank()) {
                    mockAvailableDataPacks.add(p);
                    mockEnabledDataPacks.add(p);
                }
            }
        }
        List<String> enabledList = new ArrayList<>(mockEnabledDataPacks);
        Collections.sort(enabledList);
        return new StudioPayloads.PackReloadResult(true, "DATA", 9L, enabledList, List.of(), List.of(), null);
    }
}
