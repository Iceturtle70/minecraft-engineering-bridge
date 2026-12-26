package net.engineeringbridge.pipeline;

import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.diagnostics.DiagnosticsPayloads;
import net.engineeringbridge.gameplay.*;
import net.engineeringbridge.server.GameplayHandler;
import net.engineeringbridge.server.PerceptionHandler;
import net.engineeringbridge.server.SimpleJsonParser;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.LiveErrorRingBuffer;
import net.engineeringbridge.testing.TickControlResult;
import net.engineeringbridge.world.WorldCheckpointSummary;
import net.engineeringbridge.world.WorldRollbackResult;
import net.engineeringbridge.world.perception.BlockInspectionSummary;
import net.engineeringbridge.world.perception.ContainerInspectionSummary;
import net.engineeringbridge.world.perception.ContainerSlotSummary;
import net.engineeringbridge.world.perception.WorldPerceptionController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Pure-JDK atomic declarative pipeline executor with wait_for conditions, inline assertions,
 * saved step bindings, and automatic checkpoint/rollback cleanup.
 */
public final class PipelineEngine {
    private static final int MAX_STEPS = 128;
    private static final int DEFAULT_WAIT_TIMEOUT_MS = 2000;
    private static final int MAX_WAIT_TIMEOUT_MS = 15000;

    private final GameplayController gameplayController;
    private final WorldPerceptionController perceptionController;
    private final MinecraftAdapter adapter;

    public PipelineEngine(
        GameplayController gameplayController,
        WorldPerceptionController perceptionController,
        MinecraftAdapter adapter
    ) {
        this.gameplayController = gameplayController;
        this.perceptionController = perceptionController;
        this.adapter = adapter;
    }

    public Map<String, Object> run(
        List<Map<String, Object>> steps,
        boolean stopOnError,
        Map<String, Object> checkpointBox,
        boolean autoRollback,
        boolean compact,
        boolean allowMutations
    ) {
        long startNs = System.nanoTime();
        if (steps == null || steps.isEmpty()) {
            return errorResponse("Pipeline steps cannot be empty", startNs);
        }
        if (steps.size() > MAX_STEPS) {
            return errorResponse("Too many pipeline steps (" + steps.size() + " > " + MAX_STEPS + ")", startNs);
        }

        gameplayController.validateMutationPermission(allowMutations);

        String autoCheckpointId = null;
        WorldCheckpointSummary autoCheckpoint = null;
        if (checkpointBox != null && !checkpointBox.isEmpty()) {
            int minX = SimpleJsonParser.getInt(checkpointBox, "min_x", 0);
            int minY = SimpleJsonParser.getInt(checkpointBox, "min_y", 64);
            int minZ = SimpleJsonParser.getInt(checkpointBox, "min_z", 0);
            int maxX = SimpleJsonParser.getInt(checkpointBox, "max_x", minX);
            int maxY = SimpleJsonParser.getInt(checkpointBox, "max_y", minY);
            int maxZ = SimpleJsonParser.getInt(checkpointBox, "max_z", minZ);
            boolean includePlayer = SimpleJsonParser.getBoolean(checkpointBox, "include_player", true);
            String cpId = SimpleJsonParser.getString(checkpointBox, "checkpoint_id");
            if (cpId == null || cpId.isBlank()) {
                cpId = "pipe_cp_" + System.currentTimeMillis();
            }
            autoCheckpoint = perceptionController.createWorldCheckpoint(
                cpId, minX, minY, minZ, maxX, maxY, maxZ, includePlayer
            );
            if (!autoCheckpoint.success()) {
                return errorResponse("Auto checkpoint failed: " + autoCheckpoint.error(), startNs);
            }
            autoCheckpointId = autoCheckpoint.checkpointId();
        }

        List<Map<String, Object>> stepResults = new ArrayList<>(steps.size());
        Map<String, Object> saved = new LinkedHashMap<>();
        int succeeded = 0;
        int failed = 0;
        boolean stoppedEarly = false;
        WorldRollbackResult rollbackResult = null;

        try {
            for (int i = 0; i < steps.size(); i++) {
                Map<String, Object> step = steps.get(i);
                long stepStartNs = System.nanoTime();
                Map<String, Object> result = executeSingleStep(i, step, compact, allowMutations);
                long stepMs = Math.max(0L, (System.nanoTime() - stepStartNs) / 1_000_000L);
                result.put("index", i);
                result.put("duration_ms", stepMs);
                stepResults.add(result);

                boolean ok = Boolean.TRUE.equals(result.get("success"));
                if (ok) {
                    succeeded++;
                    String saveAs = SimpleJsonParser.getString(step, "save_as");
                    if (saveAs != null && !saveAs.isBlank()) {
                        saved.put(saveAs, result.get("data"));
                    }
                } else {
                    failed++;
                    if (stopOnError) {
                        stoppedEarly = true;
                        break;
                    }
                }
            }
        } finally {
            if (autoRollback && autoCheckpointId != null) {
                rollbackResult = perceptionController.rollbackWorldCheckpoint(autoCheckpointId);
            }
        }

        long totalMs = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("status", failed == 0 ? "OK" : "FAILED");
        response.put("success", failed == 0);
        response.put("adapter_type", adapter.getAdapterType());
        response.put("is_live", adapter.isLive());
        response.put("total", steps.size());
        response.put("executed", stepResults.size());
        response.put("succeeded", succeeded);
        response.put("failed", failed);
        response.put("stopped_early", stoppedEarly);
        response.put("duration_ms", totalMs);
        if (autoCheckpoint != null) {
            response.put("checkpoint_id", autoCheckpoint.checkpointId());
        }
        if (rollbackResult != null) {
            response.put("rollback", Map.of(
                "success", rollbackResult.success(),
                "checkpoint_id", rollbackResult.checkpointId(),
                "restored_blocks", rollbackResult.restoredBlocks(),
                "restored_block_entities", rollbackResult.restoredBlockEntities(),
                "restored_player", rollbackResult.restoredPlayer(),
                "duration_ms", rollbackResult.durationMs()
            ));
        }
        if (!saved.isEmpty()) {
            response.put("saved", saved);
        }
        response.put("results", stepResults);

        List<LiveErrorRingBuffer.CapturedError> unreadErrors = BridgeRuntimeHooks.getErrorBuffer().drainUnreadForPiggyback(5);
        if (!unreadErrors.isEmpty()) {
            List<Map<String, Object>> errMaps = new ArrayList<>(unreadErrors.size());
            for (LiveErrorRingBuffer.CapturedError e : unreadErrors) {
                Map<String, Object> em = new LinkedHashMap<>();
                em.put("id", e.id());
                em.put("level", e.level());
                em.put("logger", e.logger());
                em.put("exception_class", e.exceptionClass());
                em.put("message", e.message());
                em.put("count", e.count());
                if (!e.topFrames().isEmpty()) {
                    em.put("top_frames", e.topFrames());
                }
                errMaps.add(em);
            }
            response.put("live_errors", errMaps);
        }
        return response;
    }

    private Map<String, Object> executeSingleStep(int index, Map<String, Object> step, boolean compactDefault, boolean allowMutations) {
        String op = SimpleJsonParser.getString(step, "op");
        if (op == null || op.isBlank()) {
            op = SimpleJsonParser.getString(step, "action");
        }
        if (op == null || op.isBlank()) {
            return failedStep("unknown", "Missing required step 'op'");
        }
        String normOp = op.trim().toLowerCase(Locale.ROOT);
        try {
            return switch (normOp) {
                case "command" -> {
                    String cmd = SimpleJsonParser.getString(step, "command");
                    GameplayActionResult r = gameplayController.executeCommand(cmd, allowMutations);
                    boolean cmdOk = r.success();
                    Map<String, Object> data = new LinkedHashMap<>();
                    if (r.details() instanceof Map<?, ?> details) {
                        if (details.get("command_success") instanceof Boolean cs) {
                            cmdOk = cmdOk && cs;
                            data.put("command_success", cs);
                        }
                        if (details.get("command_result") != null) {
                            data.put("command_result", details.get("command_result"));
                        }
                        if (details.get("feedback") != null) {
                            data.put("feedback", details.get("feedback"));
                        }
                    }
                    yield cmdOk
                        ? okStep(normOp, data)
                        : failedStep(normOp, r.error() != null ? r.error() : String.valueOf(data.get("feedback")), data);
                }
                case "commands_batch" -> {
                    List<String> cmds = SimpleJsonParser.getStringList(step, "commands");
                    boolean stop = SimpleJsonParser.getBoolean(step, "stop_on_error", true);
                    boolean fb = SimpleJsonParser.getBoolean(step, "include_feedback", !compactDefault);
                    CommandBatchResult b = gameplayController.executeCommandBatch(cmds, stop, fb, allowMutations);
                    Map<String, Object> data = Map.of(
                        "total", b.total(),
                        "succeeded", b.succeeded(),
                        "failed", b.failed(),
                        "duration_ms", b.durationMs()
                    );
                    yield b.success() ? okStep(normOp, data) : failedStep(normOp, b.error() != null ? b.error() : "Batch command failed", data);
                }
                case "give_item" -> {
                    String itemId = SimpleJsonParser.getString(step, "item_id");
                    int count = SimpleJsonParser.getInt(step, "count", 1);
                    String customName = SimpleJsonParser.getString(step, "custom_name");
                    List<String> lore = SimpleJsonParser.getStringList(step, "lore");
                    Map<String, String> customData = SimpleJsonParser.getStringMap(step, "custom_data");
                    String componentsSnbt = SimpleJsonParser.getString(step, "components_snbt");
                    GameplayActionResult r = gameplayController.giveItem(itemId, count, customName, lore, customData, componentsSnbt, allowMutations);
                    yield fromGameplayResult(normOp, r);
                }
                case "select_hotbar" -> {
                    int slot = SimpleJsonParser.getInt(step, "slot_index", SimpleJsonParser.getInt(step, "slot", 0));
                    yield fromGameplayResult(normOp, gameplayController.selectHotbarSlot(slot, allowMutations));
                }
                case "equip_item" -> {
                    int src = SimpleJsonParser.getInt(step, "source_slot", 0);
                    String dest = SimpleJsonParser.getString(step, "destination");
                    yield fromGameplayResult(normOp, gameplayController.equipItem(src, dest, allowMutations));
                }
                case "look_at" -> {
                    double x = SimpleJsonParser.getDouble(step, "x", 0.0);
                    double y = SimpleJsonParser.getDouble(step, "y", 64.0);
                    double z = SimpleJsonParser.getDouble(step, "z", 0.0);
                    yield fromGameplayResult(normOp, gameplayController.lookAt(x, y, z, allowMutations));
                }
                case "player_action" -> {
                    String act = SimpleJsonParser.getString(step, "player_action");
                    if (act == null || act.isBlank()) act = SimpleJsonParser.getString(step, "type");
                    if (act == null || act.isBlank()) act = "USE";
                    String hand = SimpleJsonParser.getString(step, "hand");
                    int dur = SimpleJsonParser.getInt(step, "duration_ms", 100);
                    boolean sneak = SimpleJsonParser.getBoolean(step, "sneak", false);
                    yield fromGameplayResult(normOp, gameplayController.performPlayerAction(act, hand, dur, sneak, allowMutations));
                }
                case "interact_block" -> {
                    int x = SimpleJsonParser.getInt(step, "x", 0);
                    int y = SimpleJsonParser.getInt(step, "y", 64);
                    int z = SimpleJsonParser.getInt(step, "z", 0);
                    String face = SimpleJsonParser.getString(step, "face");
                    if (face == null || face.isBlank()) face = "up";
                    String hand = SimpleJsonParser.getString(step, "hand");
                    if (hand == null || hand.isBlank()) hand = "MAIN_HAND";
                    boolean sneak = SimpleJsonParser.getBoolean(step, "sneak", false);
                    boolean inside = SimpleJsonParser.getBoolean(step, "inside_block", false);
                    yield fromGameplayResult(normOp, gameplayController.interactBlock(x, y, z, face, hand, sneak, inside, allowMutations));
                }
                case "place_block" -> {
                    int x = SimpleJsonParser.getInt(step, "x", 0);
                    int y = SimpleJsonParser.getInt(step, "y", 64);
                    int z = SimpleJsonParser.getInt(step, "z", 0);
                    String face = SimpleJsonParser.getString(step, "face");
                    yield fromGameplayResult(normOp, gameplayController.placeBlock(x, y, z, face != null ? face : "up", allowMutations));
                }
                case "mine_block" -> {
                    int x = SimpleJsonParser.getInt(step, "x", 0);
                    int y = SimpleJsonParser.getInt(step, "y", 64);
                    int z = SimpleJsonParser.getInt(step, "z", 0);
                    int dur = SimpleJsonParser.getInt(step, "duration_ms", 200);
                    yield fromGameplayResult(normOp, gameplayController.mineBlock(x, y, z, dur, allowMutations));
                }
                case "gui_open" -> fromGameplayResult(normOp, gameplayController.openInventoryScreen(allowMutations));
                case "gui_close" -> fromGameplayResult(normOp, gameplayController.closeActiveScreen(allowMutations));
                case "gui_mouse" -> {
                    double x = SimpleJsonParser.getDouble(step, "x", 0.0);
                    double y = SimpleJsonParser.getDouble(step, "y", 0.0);
                    int button = SimpleJsonParser.getInt(step, "button", 0);
                    String mouseAct = SimpleJsonParser.getString(step, "mouse_action");
                    if (mouseAct == null || mouseAct.isBlank()) mouseAct = "CLICK";
                    double scroll = SimpleJsonParser.getDouble(step, "scroll_delta", 0.0);
                    double horiz = SimpleJsonParser.getDouble(step, "horizontal_delta", 0.0);
                    boolean shift = SimpleJsonParser.getBoolean(step, "shift", false);
                    boolean ctrl = SimpleJsonParser.getBoolean(step, "ctrl", false);
                    yield fromGameplayResult(normOp, gameplayController.guiMouseInteract(x, y, button, mouseAct, scroll, horiz, shift, ctrl, allowMutations));
                }
                case "gui_act" -> {
                    String selector = SimpleJsonParser.getString(step, "selector");
                    int button = SimpleJsonParser.getInt(step, "button", 0);
                    String mouseAct = SimpleJsonParser.getString(step, "mouse_action");
                    if (mouseAct == null || mouseAct.isBlank()) mouseAct = SimpleJsonParser.getString(step, "mode");
                    if (mouseAct == null || mouseAct.isBlank()) mouseAct = "CLICK";
                    double scroll = SimpleJsonParser.getDouble(step, "scroll_delta", 0.0);
                    double horiz = SimpleJsonParser.getDouble(step, "horizontal_delta", 0.0);
                    boolean shift = SimpleJsonParser.getBoolean(step, "shift", false);
                    boolean ctrl = SimpleJsonParser.getBoolean(step, "ctrl", false);
                    int waitTicks = SimpleJsonParser.getInt(step, "wait_ticks", 2);
                    GuiActResult res = gameplayController.guiAct(selector, button, mouseAct, scroll, horiz, shift, ctrl, waitTicks, allowMutations);
                    Map<String, Object> data = new LinkedHashMap<>();
                    data.put("selector", res.selector());
                    data.put("matched_kind", res.matchedKind());
                    data.put("matched_x", res.matchedX());
                    data.put("matched_y", res.matchedY());
                    data.put("handled", res.handled());
                    data.put("screen_after", res.screenAfter());
                    data.put("screen_type_after", res.screenTypeAfter());
                    if (res.tooltipAfter() != null) data.put("tooltip_after", res.tooltipAfter());
                    if (res.slotDeltas() != null && !res.slotDeltas().isEmpty()) data.put("slot_deltas", res.slotDeltas());
                    yield res.success() ? okStep(normOp, data) : failedStep(normOp, res.error(), data);
                }
                case "gui_text" -> fromGameplayResult(normOp, gameplayController.writeGuiText(SimpleJsonParser.getString(step, "text"), allowMutations));
                case "gui_slot" -> {
                    int slotId = SimpleJsonParser.getInt(step, "slot_id", 0);
                    int btn = SimpleJsonParser.getInt(step, "button", 0);
                    String actType = SimpleJsonParser.getString(step, "action_type");
                    yield fromGameplayResult(normOp, gameplayController.clickGuiSlot(slotId, btn, actType, allowMutations));
                }
                case "inspect_block" -> {
                    int x = SimpleJsonParser.getInt(step, "x", 0);
                    int y = SimpleJsonParser.getInt(step, "y", 64);
                    int z = SimpleJsonParser.getInt(step, "z", 0);
                    BlockInspectionSummary b = perceptionController.inspectBlock(x, y, z);
                    String json = PerceptionHandler.serializeBlock(b);
                    yield okStep(normOp, SimpleJsonParser.parseObjectSafe(json));
                }
                case "inspect_container" -> {
                    int x = SimpleJsonParser.getInt(step, "x", 0);
                    int y = SimpleJsonParser.getInt(step, "y", 64);
                    int z = SimpleJsonParser.getInt(step, "z", 0);
                    String side = SimpleJsonParser.getString(step, "side");
                    boolean includeNbt = SimpleJsonParser.getBoolean(step, "include_nbt", false);
                    boolean nonEmpty = SimpleJsonParser.getBoolean(step, "non_empty", compactDefault);
                    ContainerInspectionSummary c = perceptionController.inspectContainer(x, y, z, side, includeNbt);
                    String json = PerceptionHandler.serializeContainer(c, nonEmpty, compactDefault);
                    yield okStep(normOp, SimpleJsonParser.parseObjectSafe(json));
                }
                case "inspect_block_entity" -> {
                    int x = SimpleJsonParser.getInt(step, "x", 0);
                    int y = SimpleJsonParser.getInt(step, "y", 64);
                    int z = SimpleJsonParser.getInt(step, "z", 0);
                    String side = SimpleJsonParser.getString(step, "side");
                    ContainerInspectionSummary c = perceptionController.inspectBlockEntity(x, y, z, side);
                    String json = PerceptionHandler.serializeContainer(c, compactDefault, compactDefault);
                    yield okStep(normOp, SimpleJsonParser.parseObjectSafe(json));
                }
                case "get_gui" -> {
                    boolean nonEmpty = SimpleJsonParser.getBoolean(step, "non_empty", compactDefault);
                    String json = GameplayHandler.serializeGuiStateStatic(
                        adapter.getAdapterType(), adapter.isLive(), gameplayController.getGuiState(),
                        nonEmpty, compactDefault, null, null, null
                    );
                    yield okStep(normOp, SimpleJsonParser.parseObjectSafe(json));
                }
                case "get_state" -> {
                    boolean nonEmpty = SimpleJsonParser.getBoolean(step, "non_empty", compactDefault);
                    String json = GameplayHandler.serializePlayerStateStatic(
                        adapter.getAdapterType(), adapter.isLive(), gameplayController.getPlayerState(),
                        nonEmpty, compactDefault, null, null
                    );
                    yield okStep(normOp, SimpleJsonParser.parseObjectSafe(json));
                }
                case "checkpoint_create" -> {
                    int minX = SimpleJsonParser.getInt(step, "min_x", 0);
                    int minY = SimpleJsonParser.getInt(step, "min_y", 64);
                    int minZ = SimpleJsonParser.getInt(step, "min_z", 0);
                    int maxX = SimpleJsonParser.getInt(step, "max_x", minX);
                    int maxY = SimpleJsonParser.getInt(step, "max_y", minY);
                    int maxZ = SimpleJsonParser.getInt(step, "max_z", minZ);
                    boolean incPlayer = SimpleJsonParser.getBoolean(step, "include_player", true);
                    String cpId = SimpleJsonParser.getString(step, "checkpoint_id");
                    if (cpId == null || cpId.isBlank()) cpId = "cp_" + System.currentTimeMillis();
                    WorldCheckpointSummary cp = perceptionController.createWorldCheckpoint(cpId, minX, minY, minZ, maxX, maxY, maxZ, incPlayer);
                    Map<String, Object> data = Map.of(
                        "checkpoint_id", cp.checkpointId(),
                        "block_count", cp.blockCount(),
                        "block_entity_count", cp.blockEntityCount(),
                        "includes_player", cp.includesPlayer()
                    );
                    yield cp.success() ? okStep(normOp, data) : failedStep(normOp, cp.error(), data);
                }
                case "checkpoint_rollback" -> {
                    String cpId = SimpleJsonParser.getString(step, "checkpoint_id");
                    WorldRollbackResult rb = perceptionController.rollbackWorldCheckpoint(cpId);
                    Map<String, Object> data = Map.of(
                        "checkpoint_id", rb.checkpointId(),
                        "restored_blocks", rb.restoredBlocks(),
                        "restored_block_entities", rb.restoredBlockEntities(),
                        "restored_player", rb.restoredPlayer()
                    );
                    yield rb.success() ? okStep(normOp, data) : failedStep(normOp, rb.error(), data);
                }
                case "tick_control" -> {
                    String tickAct = SimpleJsonParser.getString(step, "tick_action");
                    if (tickAct == null || tickAct.isBlank()) tickAct = SimpleJsonParser.getString(step, "mode");
                    if (tickAct == null || tickAct.isBlank()) tickAct = "STATUS";
                    int ticks = SimpleJsonParser.getInt(step, "ticks", 1);
                    float rate = SimpleJsonParser.getFloat(step, "rate", 20.0f);
                    boolean wait = SimpleJsonParser.getBoolean(step, "wait", true);
                    TickControlResult tr = adapter.controlTicks(tickAct, ticks, rate, wait);
                    Map<String, Object> data = Map.of(
                        "action", tr.action(),
                        "frozen", tr.frozen(),
                        "tick_rate", tr.tickRate(),
                        "world_time", tr.worldTime(),
                        "ticks_advanced", tr.ticksAdvanced()
                    );
                    yield tr.success() ? okStep(normOp, data) : failedStep(normOp, tr.error(), data);
                }
                case "wait_for" -> executeWaitFor(step);
                case "assert" -> executeAssert(step);
                default -> failedStep(normOp, "Unsupported pipeline op: " + op);
            };
        } catch (Exception e) {
            return failedStep(normOp, e.getMessage());
        }
    }

    private Map<String, Object> executeWaitFor(Map<String, Object> step) throws InterruptedException {
        String condition = SimpleJsonParser.getString(step, "condition");
        if (condition == null || condition.isBlank()) {
            return failedStep("wait_for", "Missing 'condition' for wait_for step");
        }
        String normCond = condition.trim().toLowerCase(Locale.ROOT);
        int timeoutMs = Math.max(50, Math.min(SimpleJsonParser.getInt(step, "timeout_ms", DEFAULT_WAIT_TIMEOUT_MS), MAX_WAIT_TIMEOUT_MS));

        if ("ticks".equals(normCond)) {
            int ticks = Math.max(1, Math.min(SimpleJsonParser.getInt(step, "ticks", 1), 600));
            if (!adapter.isLive()) {
                TickControlResult tr = adapter.controlTicks("STEP", ticks, 20.0f, true);
                return okStep("wait_for", Map.of("condition", normCond, "ticks", ticks, "world_time", tr.worldTime()));
            }
            long deadline = System.currentTimeMillis() + Math.max(timeoutMs, ticks * 60L);
            long startTick = BridgeRuntimeHooks.getLatestTick();
            long targetTick = startTick + ticks;
            while (BridgeRuntimeHooks.getLatestTick() < targetTick && System.currentTimeMillis() < deadline) {
                Thread.sleep(25L);
            }
            boolean met = BridgeRuntimeHooks.getLatestTick() >= targetTick;
            Map<String, Object> data = Map.of(
                "condition", normCond,
                "start_tick", startTick,
                "end_tick", BridgeRuntimeHooks.getLatestTick(),
                "target_tick", targetTick
            );
            return met ? okStep("wait_for", data) : failedStep("wait_for", "Timed out waiting for " + ticks + " ticks", data);
        }

        long deadline = adapter.isLive() ? System.currentTimeMillis() + timeoutMs : System.currentTimeMillis() + 50L;
        String lastDetail = "Condition not met";
        while (true) {
            EvalCheck check = evaluateCondition(normCond, step);
            if (check.passed()) {
                return okStep("wait_for", Map.of("condition", normCond, "detail", check.detail()));
            }
            lastDetail = check.detail();
            if (!adapter.isLive() || System.currentTimeMillis() >= deadline) {
                return failedStep("wait_for", "Timed out waiting for '" + normCond + "': " + lastDetail);
            }
            Thread.sleep(25L);
        }
    }

    private Map<String, Object> executeAssert(Map<String, Object> step) {
        String condition = SimpleJsonParser.getString(step, "condition");
        if (condition != null && !condition.isBlank()) {
            EvalCheck check = evaluateCondition(condition.trim().toLowerCase(Locale.ROOT), step);
            return check.passed()
                ? okStep("assert", Map.of("condition", condition, "detail", check.detail()))
                : failedStep("assert", check.detail());
        }
        String target = SimpleJsonParser.getString(step, "target");
        String expected = SimpleJsonParser.getString(step, "expected");
        if (expected == null) expected = SimpleJsonParser.getString(step, "expected_value");
        if (target == null || target.isBlank()) {
            return failedStep("assert", "Assert step requires 'condition' or 'target'");
        }
        String op = SimpleJsonParser.getString(step, "operator");
        if (op == null || op.isBlank()) op = SimpleJsonParser.getString(step, "comparison_op");
        if (op == null || op.isBlank()) op = "EQUALS";
        EvalCheck check = evaluateCondition("target:" + target.trim().toLowerCase(Locale.ROOT), Map.of(
            "expected", expected != null ? expected : "",
            "operator", op,
            "x", SimpleJsonParser.getInt(step, "x", 0),
            "y", SimpleJsonParser.getInt(step, "y", 64),
            "z", SimpleJsonParser.getInt(step, "z", 0),
            "property", String.valueOf(step.getOrDefault("property", ""))
        ));
        return check.passed()
            ? okStep("assert", Map.of("target", target, "detail", check.detail()))
            : failedStep("assert", check.detail());
    }

    private record EvalCheck(boolean passed, String detail) {}

    private EvalCheck evaluateCondition(String cond, Map<String, Object> step) {
        switch (cond) {
            case "screen_open" -> {
                GuiStateSummary g = gameplayController.getGuiState();
                String expectType = SimpleJsonParser.getString(step, "screen_type");
                String expectClass = SimpleJsonParser.getString(step, "screen_class");
                if (!g.hasActiveScreen()) {
                    return new EvalCheck(false, "no active screen");
                }
                if (expectType != null && !expectType.isBlank()) {
                    boolean m = g.screenType() != null && g.screenType().toLowerCase(Locale.ROOT).contains(expectType.toLowerCase(Locale.ROOT));
                    if (!m) return new EvalCheck(false, "screen_type=" + g.screenType() + " != " + expectType);
                }
                if (expectClass != null && !expectClass.isBlank()) {
                    boolean m = g.screenClass() != null && g.screenClass().toLowerCase(Locale.ROOT).contains(expectClass.toLowerCase(Locale.ROOT));
                    if (!m) return new EvalCheck(false, "screen_class=" + g.screenClass() + " != " + expectClass);
                }
                return new EvalCheck(true, "screen=" + g.screenClass() + " (" + g.screenType() + ")");
            }
            case "screen_closed" -> {
                GuiStateSummary g = gameplayController.getGuiState();
                return !g.hasActiveScreen()
                    ? new EvalCheck(true, "screen closed")
                    : new EvalCheck(false, "still open: " + g.screenClass());
            }
            case "block_id" -> {
                int x = SimpleJsonParser.getInt(step, "x", 0);
                int y = SimpleJsonParser.getInt(step, "y", 64);
                int z = SimpleJsonParser.getInt(step, "z", 0);
                String expected = SimpleJsonParser.getString(step, "expected");
                if (expected == null) expected = SimpleJsonParser.getString(step, "block_id");
                BlockInspectionSummary b = perceptionController.inspectBlock(x, y, z);
                boolean ok = expected != null && expected.equals(b.blockId());
                return new EvalCheck(ok, "block_id=" + b.blockId() + " expected=" + expected);
            }
            case "block_property" -> {
                int x = SimpleJsonParser.getInt(step, "x", 0);
                int y = SimpleJsonParser.getInt(step, "y", 64);
                int z = SimpleJsonParser.getInt(step, "z", 0);
                String prop = SimpleJsonParser.getString(step, "property");
                String expected = SimpleJsonParser.getString(step, "expected");
                BlockInspectionSummary b = perceptionController.inspectBlock(x, y, z);
                String actual = prop != null ? b.properties().get(prop) : null;
                boolean ok = expected != null && expected.equals(actual);
                return new EvalCheck(ok, prop + "=" + actual + " expected=" + expected);
            }
            case "container_contains" -> {
                int x = SimpleJsonParser.getInt(step, "x", 0);
                int y = SimpleJsonParser.getInt(step, "y", 64);
                int z = SimpleJsonParser.getInt(step, "z", 0);
                String side = SimpleJsonParser.getString(step, "side");
                String itemId = SimpleJsonParser.getString(step, "item_id");
                int minCount = SimpleJsonParser.getInt(step, "min_count", 1);
                ContainerInspectionSummary c = perceptionController.inspectContainer(x, y, z, side, false);
                int found = 0;
                for (ContainerSlotSummary s : c.slots()) {
                    if (itemId != null && itemId.equals(s.itemId())) {
                        found += s.count();
                    }
                }
                return new EvalCheck(found >= minCount, itemId + " count=" + found + " min=" + minCount);
            }
            case "inventory_contains" -> {
                String itemId = SimpleJsonParser.getString(step, "item_id");
                int minCount = SimpleJsonParser.getInt(step, "min_count", 1);
                InventorySummary inv = gameplayController.getPlayerState().inventory();
                int found = 0;
                for (ItemStackSummary it : inv.mainInventory()) {
                    if (itemId != null && itemId.equals(it.itemId())) {
                        found += it.count();
                    }
                }
                if (itemId != null && itemId.equals(inv.offHand().itemId())) {
                    found += inv.offHand().count();
                }
                return new EvalCheck(found >= minCount, itemId + " count=" + found + " min=" + minCount);
            }
            case "event" -> {
                String eventType = SimpleJsonParser.getString(step, "event_type");
                long sinceTick = SimpleJsonParser.getLong(step, "since_tick", 0L);
                DiagnosticsPayloads.EventsQueryResponse ev = adapter.queryEvents(
                    new DiagnosticsPayloads.EventsQueryRequest(eventType, null, sinceTick > 0 ? sinceTick : null, 10)
                );
                boolean ok = ev.count() > 0;
                return new EvalCheck(ok, "matched_events=" + ev.count());
            }
            case "target:gui.has_active_screen" -> {
                boolean actual = gameplayController.getGuiState().hasActiveScreen();
                boolean exp = Boolean.parseBoolean(SimpleJsonParser.getString(step, "expected"));
                return new EvalCheck(actual == exp, "has_active_screen=" + actual);
            }
            case "target:gui.screen_type" -> {
                String actual = gameplayController.getGuiState().screenType();
                String exp = SimpleJsonParser.getString(step, "expected");
                boolean ok = actual != null && exp != null && actual.toLowerCase(Locale.ROOT).contains(exp.toLowerCase(Locale.ROOT));
                return new EvalCheck(ok, "screen_type=" + actual + " expected=" + exp);
            }
            default -> {
                if (cond.startsWith("target:")) {
                    String tgt = cond.substring("target:".length());
                    String exp = SimpleJsonParser.getString(step, "expected");
                    PlayerStateSummary ps = gameplayController.getPlayerState();
                    String actual = switch (tgt) {
                        case "player.health" -> String.valueOf(ps.health());
                        case "player.hunger", "player.food_level" -> String.valueOf(ps.foodLevel());
                        case "player.held_item", "player.main_hand" -> ps.inventory().mainHand().itemId();
                        case "player.selected_slot" -> String.valueOf(ps.inventory().selectedSlot());
                        default -> null;
                    };
                    if (actual != null) {
                        boolean ok = exp != null && exp.equals(actual);
                        return new EvalCheck(ok, tgt + "=" + actual + " expected=" + exp);
                    }
                    var res = adapter.evaluateAssertion(new net.engineeringbridge.testing.AssertionPayloads.AssertionRequest(
                        "STATE", tgt, exp != null ? exp : "", String.valueOf(step.getOrDefault("operator", "EQUALS")), null, 1L
                    ));
                    return new EvalCheck(res.passed(), res.message());
                }
                return new EvalCheck(false, "Unsupported condition: " + cond);
            }
        }
    }

    private static Map<String, Object> fromGameplayResult(String op, GameplayActionResult r) {
        Map<String, Object> data = new LinkedHashMap<>();
        if (r.details() instanceof Map<?, ?> details) {
            for (Map.Entry<?, ?> entry : details.entrySet()) {
                data.put(String.valueOf(entry.getKey()), entry.getValue());
            }
        }
        if (r.message() != null) data.put("message", r.message());
        return r.success() ? okStep(op, data) : failedStep(op, r.error() != null ? r.error() : "Action failed", data);
    }

    private static Map<String, Object> okStep(String op, Map<String, Object> data) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("op", op);
        m.put("success", true);
        if (data != null && !data.isEmpty()) {
            m.put("data", data);
        }
        return m;
    }

    private static Map<String, Object> failedStep(String op, String error) {
        return failedStep(op, error, null);
    }

    private static Map<String, Object> failedStep(String op, String error, Map<String, Object> data) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("op", op);
        m.put("success", false);
        m.put("error", error != null ? error : "Failed");
        if (data != null && !data.isEmpty()) {
            m.put("data", data);
        }
        return m;
    }

    private Map<String, Object> errorResponse(String message, long startNs) {
        long ms = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "FAILED");
        m.put("success", false);
        m.put("adapter_type", adapter.getAdapterType());
        m.put("is_live", adapter.isLive());
        m.put("total", 0);
        m.put("executed", 0);
        m.put("succeeded", 0);
        m.put("failed", 1);
        m.put("stopped_early", false);
        m.put("duration_ms", ms);
        m.put("error", message);
        m.put("results", List.of());
        return m;
    }
}
