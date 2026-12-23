package net.engineeringbridge.capabilities;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class CapabilityRegistry {
    private static final CapabilityRegistry INSTANCE = new CapabilityRegistry();
    private final Map<String, Capability> capabilities = new ConcurrentHashMap<>();

    public static CapabilityRegistry getInstance() {
        return INSTANCE;
    }

    public CapabilityRegistry() {
        initDefaults();
    }

    private void initDefaults() {
        // Player Control
        register(new Capability(
            "player.state.read",
            "Read Player State",
            "PLAYER_CONTROL",
            "Read complete spatial, vitals, active status effects, motion, and equipment state.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.look.set",
            "Set Look Direction",
            "PLAYER_CONTROL",
            "Set player pitch (-90..90) and yaw angles directly.",
            List.of("yaw", "pitch", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.look.at",
            "Look At Coordinate",
            "PLAYER_CONTROL",
            "Calculate pitch and yaw and orient player towards target 3D world coordinates.",
            List.of("x", "y", "z", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "player.target.query",
            "Query Crosshair Target",
            "PLAYER_CONTROL",
            "Inspect what block, entity or fluid the player is currently looking at.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "player.input.move",
            "Movement Keyboard Input",
            "PLAYER_CONTROL",
            "Simulate WASD movement, jumping, sprinting, and sneaking with auto-release duration.",
            List.of("forward", "sideways", "jump", "sneak", "sprint", "duration_ms", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.action.use",
            "Use Item / Right Click",
            "PLAYER_CONTROL",
            "Perform right click / item use on main hand or offhand.",
            List.of("hand", "duration_ms", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.action.attack",
            "Attack / Left Click",
            "PLAYER_CONTROL",
            "Perform left click / entity attack / block strike.",
            List.of("duration_ms", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.action.eat",
            "Consume Food / Drink",
            "PLAYER_CONTROL",
            "Sustained right-click interaction until food/drink is consumed.",
            List.of("hand", "duration_ms", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.action.double_jump",
            "Perform Double Jump",
            "PLAYER_CONTROL",
            "Trigger secondary jump pulse in mid-air (compatible with CloudInABottle / artifacts).",
            List.of("allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.action.swap_hands",
            "Swap Main and Off Hand",
            "PLAYER_CONTROL",
            "Swap held items between main hand and offhand slots.",
            List.of("allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.action.drop",
            "Drop Selected Item",
            "PLAYER_CONTROL",
            "Drop currently held item stack from main hand.",
            List.of("allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        // Inventory & Equipment
        register(new Capability(
            "inventory.read",
            "Read Inventory & Slots",
            "INVENTORY",
            "Read all slots from player inventory (0..35), armor (head, chest, legs, feet), and offhand.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "inventory.equip",
            "Equip Slot",
            "INVENTORY",
            "Move or select item from source slot into target destination (MAIN_HAND, OFF_HAND, HEAD, CHEST, LEGS, FEET).",
            List.of("source_slot", "destination", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "inventory.give",
            "Give Test Item",
            "INVENTORY",
            "Spawn test item into player hotbar/inventory.",
            List.of("item_id", "count", "custom_name", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "inventory.hotbar.select",
            "Select Active Hotbar Slot",
            "INVENTORY",
            "Set player active hotbar selection directly (slot index 0..8).",
            List.of("slot_index", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // Mod Integrations
        register(new Capability(
            "mod.accessories.read",
            "Read Accessories & Trinkets",
            "MOD_INTEGRATION",
            "Inspect equipped items in Accessories and Trinkets slots via safe dynamic reflection.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "mod.accessories.equip",
            "Equip Accessory Slot",
            "MOD_INTEGRATION",
            "Directly equip item from inventory into target Accessory/Trinket slot via reflection.",
            List.of("source_slot", "accessory_slot", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // GUI Control
        register(new Capability(
            "gui.screen.inspect",
            "Inspect Open Screen",
            "GUI",
            "Inspect currently active Minecraft GUI screen, class name, title, widgets, and ScreenHandler slots.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "gui.inventory.open",
            "Open Inventory Screen",
            "GUI",
            "Open player inventory GUI screen.",
            List.of("allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "gui.screen.close",
            "Close Active Screen",
            "GUI",
            "Close whatever screen is currently open, returning to in-game view.",
            List.of("allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "gui.slot.click",
            "Click Screen Slot",
            "GUI",
            "Click slot inside open ScreenHandler (PICKUP, QUICK_MOVE, SWAP, THROW, etc.).",
            List.of("slot_id", "button", "action_type", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "gui.button.click",
            "Click Screen Button",
            "GUI",
            "Click button or clickable widget by index or text label.",
            List.of("widget_index", "widget_label", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "gui.text.write",
            "Input Text into Field",
            "GUI",
            "Type text into active focused EditBoxWidget / TextFieldWidget.",
            List.of("text", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // World & Blocks
        register(new Capability(
            "world.block.mine",
            "Mine / Break Block",
            "WORLD_INTERACTIONS",
            "Attack and break block at specified coordinates using interaction manager.",
            List.of("x", "y", "z", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.block.place",
            "Place Block",
            "WORLD_INTERACTIONS",
            "Place currently held block at specified coordinates and block face.",
            List.of("x", "y", "z", "face", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.command.execute",
            "Execute Safe Command",
            "WORLD_INTERACTIONS",
            "Execute authorized gameplay test command (e.g. /gamemode, /effect, /damage).",
            List.of("command", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.damage",
            "Inflict Player Damage",
            "PLAYER_CONTROL",
            "Inflict authoritative damage to test combat, armor, or emergency rescue mechanics.",
            List.of("amount", "damage_type", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "player.health.set",
            "Set Player Health",
            "PLAYER_CONTROL",
            "Set player health directly under IntegratedServer authority.",
            List.of("health", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        // Observation & Safety
        register(new Capability(
            "visual.screenshot.capture",
            "Capture Framebuffer Screenshot",
            "OBSERVATION",
            "Direct native capture of current framebuffer into PNG file.",
            List.of("filename_prefix"),
            "READ_ONLY",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "safety.emergency_stop",
            "Emergency Stop",
            "SAFETY",
            "Immediately halt all inputs, release pressed keys, and reset movement vectors.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.VERIFIED_MOCK_ONLY
        ));

        register(new Capability(
            "chat.read",
            "Read Chat HUD Messages",
            "OBSERVATION",
            "Read recent in-game chat, system messages, and mod announcements.",
            List.of("limit", "query"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "input.key.press",
            "Simulate Key Press",
            "PLAYER_CONTROL",
            "Simulate direct client key press (e.g. K for mod menus, ESC to close).",
            List.of("key_code", "key_name", "duration_ms", "allow_mutations"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // Autonomous World Perception & Spatial Intelligence Engine 3.0
        register(new Capability(
            "world.block.inspect",
            "Inspect Block & BlockState",
            "WORLD_PERCEPTION",
            "Universal block inspection: XYZ, registry ID, namespace, BlockState properties, physics, collision/outline geometry, fluid state, light levels, harvestability.",
            List.of("x", "y", "z"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.region.scan",
            "Regional Block Scan",
            "WORLD_PERCEPTION",
            "Bounded 3D volume block scan with chunk-safety checks, pagination, and block ID/air filtering.",
            List.of("min_x", "min_y", "min_z", "max_x", "max_y", "max_z", "include_air", "offset", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.block.search",
            "Search Blocks in Vicinity",
            "WORLD_PERCEPTION",
            "Search for specific block types or tags within radius around origin.",
            List.of("origin_x", "origin_y", "origin_z", "radius", "block_id", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.block.watch",
            "Watch Block Changes",
            "WORLD_PERCEPTION",
            "Register or check coordinates for BlockState updates and block change detection.",
            List.of("x", "y", "z", "action"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.block_entity.inspect",
            "Inspect Block Entity",
            "WORLD_PERCEPTION",
            "Universal block entity data inspection including modded BEs and custom NBT/components.",
            List.of("x", "y", "z"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.container.inspect",
            "Universal Container Inspection",
            "WORLD_PERCEPTION",
            "Inspect chests, double chests, barrels, hoppers, furnaces with full slot contents and cook/burn progress.",
            List.of("x", "y", "z"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.entity.scan",
            "Universal Entity Scanner",
            "WORLD_PERCEPTION",
            "Scan mobs, players, dropped items, projectiles, and vehicles with spatial bounds and category filtering.",
            List.of("origin_x", "origin_y", "origin_z", "radius", "category", "entity_type", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.entity.inspect",
            "Inspect Entity Details",
            "WORLD_PERCEPTION",
            "Deep entity inspection: UUID, vitals, motion, equipment, status effects, dropped item data, line-of-sight.",
            List.of("uuid"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.entity.track",
            "Track Entity Motion",
            "WORLD_PERCEPTION",
            "Track living status, velocity, and distance changes of a specific entity UUID over time.",
            List.of("uuid"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.spatial.query",
            "Spatial Voxel & Clearance Query",
            "WORLD_PERCEPTION",
            "3D occupancy, clearance height, solid/air counts, hazards (lava, fire), and walkability analysis.",
            List.of("origin_x", "origin_y", "origin_z", "radius", "check_walkable"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.raycast.query",
            "Spatial Raycast Query",
            "WORLD_PERCEPTION",
            "Raycast from player gaze or custom ray to detect blocks, entities, fluids, hit face, and obstacles.",
            List.of("origin_x", "origin_y", "origin_z", "dir_x", "dir_y", "dir_z", "max_distance", "include_fluids", "include_entities"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "player.perception.read",
            "Read Player Spatial Perception",
            "PLAYER_CONTROL",
            "Exact eye/camera positions, normalized 3D gaze vector, crosshair target, reachability, locomotion and collision states.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.navigation.inspect",
            "Inspect Walkability & Navigation Path",
            "WORLD_PERCEPTION",
            "Evaluate traversability, doors, stairs, slabs, drop hazards, and generate waypoints.",
            List.of("start_x", "start_y", "start_z", "dest_x", "dest_y", "dest_z"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.observation.snapshot",
            "Create World Observation Snapshot",
            "WORLD_PERCEPTION",
            "Capture thread-safe memory snapshot of block states and entities within bounded region.",
            List.of("min_x", "min_y", "min_z", "max_x", "max_y", "max_z", "custom_id"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "world.observation.diff",
            "Diff World Observation Snapshots",
            "WORLD_PERCEPTION",
            "Fast delta comparison between two snapshots or snapshot vs current world for block/entity changes.",
            List.of("base_snapshot_id", "target_snapshot_id"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // Bridge 4.0 Advanced Diagnostics & Tracing
        register(new Capability(
            "diagnostics.events.query",
            "Query Event Ring Buffer",
            "DIAGNOSTICS",
            "Query recorded lifecycle, block, entity, inventory, and mod events with filtering.",
            List.of("type", "correlationId", "sinceTick", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "diagnostics.packets.query",
            "Query Packet Traces",
            "DIAGNOSTICS",
            "Query clientbound/serverbound packet telemetry with payload summaries and redaction.",
            List.of("direction", "type", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "diagnostics.packets.config",
            "Configure Packet Tracing",
            "DIAGNOSTICS",
            "Opt-in enable or disable packet tracing to preserve performance during gameplay.",
            List.of("enabled"),
            "ADMIN",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "diagnostics.ticks.query",
            "Query Tick Diagnostics",
            "DIAGNOSTICS",
            "Retrieve client/server tick duration history, MSPT, instantaneous TPS, and entity counts.",
            List.of("samples"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "tracer.mod.begin",
            "Begin Mod Interaction Trace",
            "TRACER",
            "Initiate a correlated interaction trace session capturing causality, events, and timings.",
            List.of("traceId", "actionName", "heldItem", "targetBlock"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "tracer.mod.end",
            "End Mod Interaction Trace",
            "TRACER",
            "Finalize an interaction trace and synthesize a multi-mod causal report with hypothesis verification.",
            List.of("traceId", "worldChanges", "toolTags"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // Bridge 4.0 Universal Data Component & Registry Inspection
        register(new Capability(
            "inspect.item.components",
            "Inspect Item Data Components",
            "INSPECTION",
            "Inspect 1.21.1 Data Components, custom data, lore, enchantments, and attribute modifiers.",
            List.of("targetSlot", "containerSlot", "containerX", "containerY", "containerZ"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "inspect.item.diff",
            "Diff Item Stacks",
            "INSPECTION",
            "Compute structured delta between two item stacks across components, count, and durability.",
            List.of("baseSlot", "targetSlot"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "inspect.registry.query",
            "Query Dynamic Registry",
            "INSPECTION",
            "Enumerate and search registered items, blocks, entities, fluids, and enchantments.",
            List.of("registryId", "namespaceFilter", "searchFilter", "offset", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "inspect.tag.query",
            "Query Registry Tag",
            "INSPECTION",
            "Inspect all entries contained within a named registry tag (e.g. #minecraft:mineable/axe).",
            List.of("registryId", "tagId"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // Bridge 4.0 Deterministic Testing & Temporal Snapshots
        register(new Capability(
            "testing.fixture.setup",
            "Setup Deterministic Test Fixture",
            "TESTING",
            "Prepare isolated test environment with predefined blocks, inventory items, and entities.",
            List.of("fixtureId", "playerHealth", "playerHunger", "clearInventory", "items", "equipment", "blocks", "entities"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.fixture.cleanup",
            "Cleanup Test Fixture",
            "TESTING",
            "Tear down test fixtures, despawning entities and clearing placed blocks.",
            List.of("fixtureId", "despawnEntities", "restoreBlocks", "clearInventory"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.assertion.evaluate",
            "Evaluate Deterministic Assertion",
            "TESTING",
            "Evaluate assertions against player state, inventory, cooldowns, or temporal deltas.",
            List.of("assertionType", "target", "expectedValue", "comparisonOp", "tolerance", "timeoutTicks"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.snapshot.capture",
            "Capture Temporal State Snapshot",
            "TESTING",
            "Capture deep composite state snapshot across player, inventory, entities, and screens.",
            List.of("snapshotId"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.history.timeline",
            "Query Temporal History Timeline",
            "TESTING",
            "Retrieve history of temporal state snapshots and sequential delta transitions.",
            List.of("sinceTick", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "diagnostics.memory.profile",
            "Technical Memory Profiler",
            "DIAGNOSTICS",
            "Persist and correlate test suite runs, commit hashes, failure signatures, and regressions.",
            List.of("runId", "status", "suite"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.harness.scenario",
            "Automated Test Scenario Harness",
            "TESTING",
            "Execute deterministic multi-phase scenario (preflight -> snapshot -> fixture -> action -> assert -> cleanup).",
            List.of("scenarioName", "timeoutSeconds"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "inspection.container.components",
            "Inspect Container Item Components",
            "INSPECTION",
            "Inspect data components of item stacks within block entity containers and inventories.",
            List.of("containerX", "containerY", "containerZ", "containerSlot"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        // Bridge 4.1 Capabilities
        register(new Capability(
            "doctor.diagnose",
            "Bridge Doctor Diagnostic",
            "DOCTOR",
            "Runs comprehensive multi-point health check across REST, MCP, capabilities, toolchains, and instances.",
            List.of("includeToolchains", "includeNetwork"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "doctor.repair",
            "Bridge Doctor Auto-Repair",
            "DOCTOR",
            "Applies safe non-destructive automatic repairs to configuration, schemas, keybinds, and tokens.",
            List.of("repairTargets", "dryRun"),
            "ADMIN",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "diagnostics.root_cause.analyze",
            "Advanced Root Cause Analyzer",
            "DIAGNOSTICS",
            "Correlates logs, stacktraces, events, packets, mixins, and diffs to classify root causes into CONFIRMED, PROBABLE, or HYPOTHETICAL.",
            List.of("errorSignature", "logLookback", "traceId"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "diagnostics.mod_conflicts.analyze",
            "Mod Conflict Analyzer",
            "DIAGNOSTICS",
            "Scans for Mixin injection conflicts, event handler priorities, and registry clashes across installed mods.",
            List.of("modIds", "targetClasses"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.scenario.record",
            "Scenario Recording",
            "TESTING",
            "Records test baseline state, input sequence, events, and state mutations for reproducible playback.",
            List.of("scenarioName", "captureEvents", "captureFrametimes"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.scenario.replay",
            "Deterministic Scenario Replay",
            "TESTING",
            "Replays recorded test sequence in isolated testbed, detects non-determinism, and calculates repeatability score.",
            List.of("recordingId", "toleranceMs", "strictStateCheck"),
            "MUTATING_TEST",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.scenario.list",
            "List Recorded Scenarios",
            "TESTING",
            "Enumerate existing test scenario recordings with metadata, duration, and pass status.",
            Collections.emptyList(),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "testing.smart_generator.generate",
            "Smart Test Generator",
            "TESTING",
            "Synthesizes unit, integration, and E2E test scenarios from mod metadata, Java code, and Data Components.",
            List.of("modId", "testType", "targetClass"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "benchmark.regression.analyze",
            "Performance Regression Finder",
            "BENCHMARK",
            "Compares frametimes, MSPT, TPS, GC pauses, and JFR samples between builds and commits to pinpoint regressions.",
            List.of("baselineCommit", "targetCommit", "metricThresholds"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "memory.technical.query",
            "Query Technical Memory",
            "MEMORY",
            "Searches persistent technical memory, test runs, error signatures, and evidence records.",
            List.of("query", "suite", "limit"),
            "READ_ONLY",
            "1.21.1",
            Capability.IMPLEMENTED
        ));

        register(new Capability(
            "memory.evidence.store",
            "Store Evidence Record",
            "MEMORY",
            "Stores verified test evidence, regression findings, or diagnostics linked to commit hash and temporal snapshots.",
            List.of("evidenceType", "claim", "data", "commitHash"),
            "ADMIN",
            "1.21.1",
            Capability.IMPLEMENTED
        ));
    }

    public void register(Capability capability) {
        capabilities.put(capability.id(), capability);
    }

    public void updateStatus(String id, String newStatus) {
        Capability existing = capabilities.get(id);
        if (existing != null) {
            capabilities.put(id, new Capability(
                existing.id(),
                existing.name(),
                existing.category(),
                existing.description(),
                existing.parameters(),
                existing.securityLevel(),
                existing.minecraftVersion(),
                newStatus
            ));
        }
    }

    public List<Capability> getAll() {
        return new ArrayList<>(capabilities.values());
    }

    public Optional<Capability> getById(String id) {
        return Optional.ofNullable(capabilities.get(id));
    }

    public List<Capability> getByCategory(String category) {
        List<Capability> result = new ArrayList<>();
        for (Capability c : capabilities.values()) {
            if (c.category().equalsIgnoreCase(category)) {
                result.add(c);
            }
        }
        return result;
    }
}
