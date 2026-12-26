# AGENTS.md — Operational Rules & Protocol for AI Coding Agents

> **CRITICAL DIRECTIVE FOR ALL AUTONOMOUS AI AGENTS (Antigravity, Codex, Claude, etc.)**  
> Read this document in full before interacting with the Minecraft Engineering Bridge 5.1.  
> **RULE:** You are permitted to consume the Bridge APIs, MCP tools, and skills. You must NEVER modify files within the `minecraft_engineering_bridge` repository unless you are explicitly assigned to develop the Bridge platform itself.

---

## 1. Core Philosophy: The Bridge is NOT a Bot

The **Minecraft Engineering Bridge 5.1** is explicitly **NOT a Minecraft bot** or gameplay automation script.

It is a **precision engineering diagnostics, telemetry, root-cause analysis, and deterministic automated testing platform** designed to provide AI development agents with structural, verified, deterministic access to Minecraft Fabric 1.21.1 game state and mod ecosystems.

### The Five Golden Axioms:
1. **Zero Guessing:** Never guess whether a mod feature or block interaction succeeded. Always verify with `/api/v1/inspect/*`, `/api/v1/diagnostics/events`, or `/api/v1/testing/assert`.
2. **Evidence Before Claims:** Every claim that a feature works, a bug is fixed, or a mod ability activates must be supported by empirical evidence (event logs, packet traces, temporal snapshots, or assertion results).
3. **Zero Interference with User Gameplay:** The user's active Minecraft session, productive user worlds, and window focus must NEVER be disturbed. All background tests run headless via `MockMinecraftAdapter` or windowed in designated test worlds without fullscreen or focus stealing.
4. **Data Component Supremacy:** Minecraft 1.21.1 replaced item NBT with typed **Data Components** (`minecraft:custom_data`, `minecraft:enchantments`, `minecraft:attribute_modifiers`, etc.). Use the structured inspection endpoints and `components_snbt` (`inventory/give`, `ItemStackSummary`) instead of legacy item NBT hacks.
5. **Deterministic Test Lifecycle:** Every test scenario must execute all 7 phases:
   `Preflight -> Temporal Snapshot -> Fixture Setup -> Action -> Assertion -> Evidence -> Cleanup`.

---

## 2. Dynamic Discovery & Capability Registry

Before making assumptions about available endpoints or tools, execute dynamic capability discovery:

### Via REST:
```http
GET /api/v1/capabilities
X-Bridge-Token: <session-token>
```

### Via MCP (Token-Minimal Router Mode — Default):
```json
{
  "tool": "mc_schema",
  "arguments": { "domain": "diagnose" }
}
```
> Note: Opt-in to the 58 legacy 4.2 tool names by setting `BRIDGE_MCP_MODE=legacy`.

The registry enumerates all **94 capabilities** across 16 categories (`READ_ONLY`, `MUTATING_TEST`, `ADMIN` security tiers):
- `READ_ONLY`: Safe to invoke anytime (telemetry, perception, event inspection, registry queries).
- `MUTATING_TEST`: Permitted only in isolated test worlds (`Engineering_Autonomous_Test_World`) or mock adapters.
- `ADMIN`: Configuration and repair actions (toggling packet tracing, Bridge Doctor repairs).

---

## 3. Security & Safety Barriers

1. **Loopback Only:** The HTTP server binds exclusively to `127.0.0.1`.
2. **Authentication:** Every mutating request must include the `X-Bridge-Token` header. The token is discovered via `lifecycle.get_session_token()`.
3. **Window Mode Enforcement:** Instances launched for automated tests MUST run with `fullscreen: false` in `options.txt` and never grab the mouse or steal focus.
4. **Absolute Quarantine:** Never execute `/api/v1/gameplay/*` mutating commands in worlds other than designated test worlds.

---

## 4. Advanced Engineering Workflows

### 4.1 Universal Mod Inspection, GUI Control & Batch Setup
```python
from bridge_companion.client import BridgeClient

with BridgeClient() as client:
    # Fast synchronous setup batch with direct feedback
    batch = client.execute_commands_batch([
        "setblock 10 64 10 minecraft:barrel[facing=up]",
        "item replace block 10 64 10 container.0 with minecraft:diamond 5",
    ])

    # Inspect Transfer API (ItemStorage.SIDED) & server BlockEntity NBT
    container = client.inspect_container(10, 64, 10, side="up", include_nbt=True)
    # Give & round-trip typed 1.21.1 Data Components via SNBT
    client.give_item("minecraft:paper", count=1, components_snbt='[minecraft:custom_name=\'"Tag"\']')
    # Right-click block with sneak control and operate mod GUIs by coordinates + Shift/Ctrl
    client.interact_block(10, 64, 10, face="up", sneak=False)
    gui = client.get_gui_state()
    if gui.has_active_screen and gui.gui_left is not None and gui.slots:
        client.gui_mouse(gui.gui_left + gui.slots[0].x + 8, gui.gui_top + gui.slots[0].y + 8, shift=True)
```

### 4.2 Bridge Doctor & Environment Self-Repair
Before running tests, verify toolchain health:
```python
from bridge_companion.client import BridgeClient

client = BridgeClient()

# Diagnose toolchains, REST API, Prism testbed, and skills
report = client.diagnose_environment(check_network=True)
if report.overall_status == "UNHEALTHY":
    # Apply automatic non-destructive repairs
    client.repair_environment(targets=["sync_skills", "testbed_token", "testbed_options"])
```

### 4.3 Root-Cause Analysis (CONFIRMED / PROBABLE / HYPOTHETICAL)
When diagnosing a crash or unexpected mod behavior:
```python
# MCP Tool: minecraft_analyze_root_cause
report = client.analyze_root_cause(
    raw_stacktrace=stacktrace_str,
    logs=recent_log_lines,
    git_diff_summary=diff_text
)
print("Confidence:", report.overall_confidence)
print("Primary cause:", report.primary_root_cause)
for finding in report.findings:
    print(f"[{finding.confidence}] {finding.title}: {finding.recommended_fix}")
```

### 4.4 Mod Conflict & Mixin Collision Auditing
```python
# MCP Tool: minecraft_analyze_mod_conflicts
conflict_report = client.analyze_mod_conflicts()
for c in conflict_report.conflicts:
    print(f"[{c.severity}] {c.conflict_type} on {c.target_element}: {c.resolution}")
```

### 4.5 Record & Replay with Repeatability Scoring
```python
# Record test scenario
recording = client.record_scenario(
    name="scenario_axe_harvest",
    fixture=fixture_request,
    actions=[
        {"offset_ms": 0, "action_type": "INPUT", "parameters": {"forward": 1.0, "duration_ms": 150}},
    ],
    assertions=[
        {"target": "player.health", "expected_value": "20.0"}
    ]
)

# Replay and verify repeatability
replay = client.replay_scenario(recording_id=recording.recording_id)
assert replay.classification == "DETERMINISTIC"
assert replay.repeatability_score >= 0.95
```

### 4.6 Smart Test Synthesis
```python
# Synthesize unit and integration tests from Java source
test_suite = client.generate_smart_tests(
    java_source_code=mod_java_source,
    mod_id="my_custom_mod"
)
```

### 4.7 Performance Regression Detection
```python
# Compare frametimes, MSPT, and GC pauses between commits
perf_report = client.find_performance_regressions(
    baseline_profile=base_profile,
    target_profile=target_profile
)
if perf_report.verdict == "REGRESSION_DETECTED":
    print("Regressed metrics:", perf_report.regressed_metrics)
    print("Hypothesized causes:", perf_report.hypothesized_causes)
```

### 4.8 Technical Memory & Empirical Evidence
Store verification proofs so future agent sessions have verifiable evidence:
```python
client.store_evidence(
    claim="1.21.1 Data Components verified for diamond_axe",
    evidence_type="TEST_ASSERTION",
    data={"components": ["minecraft:custom_data", "minecraft:max_damage"], "result": "PASS"},
    status="CONFIRMED"
)
```

### 4.9 Bridge 5.0 Token-Minimal Pipelines, Semantic GUI, Checkpoints, Time-Machine & HotSwap
```python
with BridgeClient() as client:
    # 1. Atomic multi-step pipeline with wait_for + automatic rollback
    pipe = client.run_pipeline(
        steps=[
            {"op": "command", "command": "setblock 10 64 10 minecraft:barrel[facing=up]"},
            {"op": "interact_block", "x": 10, "y": 64, "z": 10, "sneak": False},
            {"op": "wait_for", "condition": "screen_open", "timeout_ticks": 20},
            {"op": "gui_act", "selector": "slot:item=minecraft:diamond", "shift": True},
        ],
        checkpoint_box={"min_x": 9, "min_y": 63, "min_z": 9, "max_x": 11, "max_y": 65, "max_z": 11},
        auto_rollback=True,
        compact=True,
    )

    # 2. Cropped Set-of-Mark GUI screenshot & delta/compact polling
    gui = client.get_gui_state(non_empty=True, compact=True, since_rev=None)
    shot = client.capture_screenshot(crop="gui", annotate=True, grid=True)

    # 3. World checkpoint rollback, Tick Time-Machine & Live Mixin/Error Introspection
    client.create_checkpoint(9, 63, 9, 11, 65, 11, checkpoint_id="cp_box")
    client.control_ticks("FREEZE")
    client.control_ticks("STEP", ticks=10)
    client.control_ticks("UNFREEZE")
    client.rollback_checkpoint("cp_box")

    mixins = client.inspect_mixins("HandledScreen")
    errors = client.get_live_errors()
```

### 4.10 Bridge 5.1 Live Creative Studio (Shaders, Packs & Mod Dev)
```python
from bridge_companion import studio

with BridgeClient() as client:
    # 1. Inspect Iris shader pipeline & hot-reload with structured GLSL errors
    status = client.get_studio_shader_status()
    reloaded = studio.sync_and_reload_shader(client, project_dir="../minecraft_studio_projects/my_shader")

    # 2. Visual A/B look-dev screenshot comparison (MSE, PSNR, luma, clipping, diff PNG)
    ab = studio.run_shader_ab_test(client, project_dir="../minecraft_studio_projects/my_shader")

    # 3. Validate JSON & live-reload resource packs or integrated-server datapacks
    rp = studio.sync_and_reload_resourcepack(client, project_dir="../minecraft_studio_projects/my_rp")
    dp = studio.sync_and_reload_datapack(client, project_dir="../minecraft_studio_projects/my_dp")

    # 4. Scaffold, Gradle-build (JDK 21 remapJar), HotSwap via JDWP, and verify Fabric 1.21.1 mods
    cycle = studio.run_mod_dev_cycle("../minecraft_studio_projects/my_mod", prefer_hotswap=True)
```

---

## 5. Professional Agent Skills Matrix

All skills are available in `skills/<skill_name>/SKILL.md` and registered in `~/.gemini/config/skills/`:

| Skill | Role | Primary Router / HTTP Surfaces |
| --- | --- | --- |
| `minecraft-mod-debugger` | Crash, GLSL & exception triage | `mc_diagnose` (`errors`, `events`, `root_cause`), `mc_studio` (`shader_reload`), `LiveLogSentinel` |
| `minecraft-fabric-test-engineer` | Atomic pipelines, tick control, studio A/B & mod cycle | `mc_pipeline`, `mc_world` (`checkpoint`/`rollback`), `mc_testing`, `mc_studio` |
| `minecraft-performance-profiler` | Frametime jitter, shader compile/FPS, MSPT, GC pauses | `mc_diagnose` (`frametimes`, `ticks`, `regression`), `mc_studio` (`shader_ab_test`) |
| `minecraft-mixin-inspector` | Live JVM Mixin inspection & collision audits | `mc_diagnose` (`mixins`, `mod_conflicts`, `trace_begin`), `mc_studio` (`mod_cycle`) |
| `minecraft-bridge-doctor` | Toolchain inspection, warm-standby & JDWP repair | `mc_diagnose` (`doctor`, `repair`), `mc_lifecycle` |
| `minecraft-release-verifier` | Pre-delivery 6-gate release verification | `mc_lifecycle` (`status`), `mc_pipeline`, `mc_studio`, `mc_diagnose` (`store_evidence`) |
