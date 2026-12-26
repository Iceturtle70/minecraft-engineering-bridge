# MINECRAFT ENGINEERING BRIDGE 5.1
## Live Creative Studio, Token-Minimal Router MCP, Atomic Pipelines, Semantic GUI & Live Mixin/Time-Machine Platform
### Minecraft 1.21.1 Fabric | Java 21 | Python 3.11+ | 9 Router MCP Tools (Legacy 58 Opt-In) | 94 Capabilities | 6 Core Agent Skills

---

> ## 🤖 FOR AI AGENTS — READ THIS FIRST
>
> **MANDATORY OPERATIONAL PROTOCOL FOR EXTERNAL AI AGENTS (Antigravity, Codex, Cursor, Claude):**
>
> 1. **THE BRIDGE IS NOT A BOT:**  
>    This platform is explicitly an **instrumentation, diagnostics, telemetry, and deterministic testing harness**. Never treat it as a video game automation bot.
> 2. **CROSS-PROJECT USAGE BOUNDARY (STRICT WRITE PROTECTION):**  
>    You are permitted and encouraged to connect to the Bridge HTTP endpoints, query capabilities, invoke MCP tools, and activate skills.  
>    **HOWEVER, YOU MUST NEVER MODIFY FILES WITHIN the `minecraft_engineering_bridge` repository** when working on client mods or external tasks. The Bridge is read-only for external projects.
> 3. **DYNAMIC CAPABILITY DISCOVERY (ZERO GUESSING):**  
>    Before assuming an API endpoint or capability exists, query the dynamic registry via `GET /api/v1/capabilities` or via MCP `mc_schema(domain="...")`. There are **94 active capabilities** exposed across **9 compact Router MCP tools** (`mc_lifecycle`, `mc_player`, `mc_world`, `mc_gui`, `mc_pipeline`, `mc_diagnose`, `mc_testing`, `mc_studio`, `mc_schema`), with all **58 legacy tool names** opt-in via `BRIDGE_MCP_MODE=legacy`.
> 4. **EVIDENCE BEFORE CLAIMS:**  
>    Never assert that a bug is fixed, a mod ability works, or an interaction succeeds without empirical proof. Capture live errors (`mc_diagnose(action="errors")`), inspect applied mixins (`mc_diagnose(action="mixins")`), verify assertions via atomic `mc_pipeline`, inspect typed 1.21.1 Data Components (`mc_diagnose(action="inspect_item")`), and store evidence in technical memory (`mc_diagnose(action="store_evidence")`).
> 5. **ABSOLUTE SAFETY & USER ISOLATION:**  
>    - **User Gameplay is Sacred:** Never grab mouse focus, never simulate blind keystrokes against active windows, and never launch instances in fullscreen mode (`fullscreen: false` in `options.txt` is strictly enforced).
>    - **Productive World Protection:** All mutating actions, item spawning, and block edits are quarantined strictly to designated test worlds (`Engineering_Autonomous_Test_World`) or in-memory `MockMinecraftAdapter`. Productive user worlds are permanently locked and read-only.
> 6. **DATA COMPONENT SUPREMACY (1.21.1):**  
>    Minecraft 1.21.1 replaced legacy item NBT with typed **Data Components** (`minecraft:custom_data`, `minecraft:enchantments`, `minecraft:attribute_modifiers`, etc.). Use `/api/v1/inspect/item`, `/api/v1/inspect/item/diff`, and `components_snbt` on inventory/give endpoints instead of legacy item NBT hacks.
> 7. **DETERMINISTIC 7-PHASE TEST PROTOCOL:**  
>    Always execute test scenarios through the deterministic lifecycle:  
>    `Preflight -> Temporal Snapshot -> Fixture Setup -> Action -> Assertion -> Evidence -> Cleanup`.

---

## 1. System Architecture

The Minecraft Engineering Bridge 5.1 operates over an authenticated Keep-Alive loopback HTTP interface (`127.0.0.1:28888`) and stdio-based Model Context Protocol (MCP):

```
┌────────────────────────────────────────────────────────────────────────┐
│                   EXTERNAL AI AGENTS & CODING TOOLS                    │
│                 (Antigravity, Codex, Cursor, Claude)                   │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ stdio / JSON-RPC
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│                    PYTHON COMPANION & MCP ENGINE                       │
│  • Router MCP Server (9 Tools <6.5 KB Schema, >90% Wire Compression)   │
│  • Live Creative Studio (Scaffold, Gradle JDK 21, JDWP HotSwap, Diff)  │
│  • Persistent HTTP Keep-Alive Session (BridgeClient context manager)   │
│  • Bridge Doctor & Toolchain Health Management Engine                  │
│  • Advanced Root-Cause & Mod Conflict Analyzer (CONFIRMED/PROBABLE)   │
│  • Record & Replay Engine with Non-Determinism Repeatability Scoring   │
│  • Smart Test Generator (Synthesizes Unit, Integration, & E2E Tests)   │
│  • Performance Regression Finder (Frametimes, 1%-Low, MSPT, GC Pauses) │
│  • Technical Memory Engine (Evidence Records & History Diffing)       │
└───────────────────────────────────┬────────────────────────────────────┘
                                    │ HTTP / REST (X-Bridge-Token)
                                    ▼
┌────────────────────────────────────────────────────────────────────────┐
│                   MINECRAFT FABRIC MOD 5.1 (JAVA 21)                   │
│                                                                        │
│  ┌───────────────────────┐  ┌───────────────────────────────────────┐  │
│  │ Bridge HTTP Server    │  │ Diagnostics, Studio & Telemetry       │  │
│  │ (Sun HttpServer)      │  │ • StudioHandler (Iris/Packs/ImgDiff)  │  │
│  │ • 94 Capabilities     │  │ • Event & LiveErrorRingBuffer         │  │
│  │ • StateRevisionTracker│  │ • Packet & Render Frametime Mixins    │  │
│  │ • Atomic Pipelines    │  │ • LiveMixinInspector & Time-Machine   │  │
│  └───────────────────────┘  └───────────────────────────────────────┘  │
│  ┌───────────────────────┐  ┌───────────────────────────────────────┐  │
│  │ Inspection, GUI & Mod │  │ Automated Testing & History           │  │
│  │ Compatibility (1.21.1)│  │ • Deterministic Test Fixtures         │  │
│  │ • Transfer API & NBT  │  │ • State & Delta Assertions            │  │
│  │ • Recursive GUI+Mouse │  │ • Temporal Multi-State Snapshots      │  │
│  │ • Components & Batch  │  │ • Timeline History & Delta Tracking   │  │
│  └───────────────────────┘  └───────────────────────────────────────┘  │
│                                                                        │
│  ┌──────────────────────────────────────────────────────────────────┐  │
│  │ Dual Adapter Abstraction Layer                                   │  │
│  │ • LiveMinecraftAdapter: Real Fabric 1.21.1 client/integrated server│  │
│  │ • MockMinecraftAdapter: Headless in-memory test harness          │  │
│  └──────────────────────────────────────────────────────────────────┘  │
└────────────────────────────────────────────────────────────────────────┘
```

---

## 2. Quick Start & Setup

### Prerequisites
- **Java Development Kit:** JDK 21 (e.g., Amazon Corretto 21 or Eclipse Adoptium 21)
- **Python:** Python 3.11+ with `uv` package manager
- **Minecraft:** Fabric Loader 0.16.10+ for Minecraft 1.21.1

### 2.1 Build the Java Mod
```powershell
$env:JAVA_HOME = "<path-to-jdk21>"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
cd .\bridge-mod
.\gradlew.bat compileJava test build
```

### 2.2 Run Standalone Headless Bridge (Headless Mock Mode)
```powershell
$env:JAVA_HOME = "<path-to-jdk21>"
$env:BRIDGE_STANDALONE_TOKEN = "<your-session-token>"
java -cp "build/classes/java/main" net.engineeringbridge.server.BridgeHttpServer 28888
```

### 2.3 Run Python Companion Verification
```powershell
cd .\bridge-companion
uv run --no-sync pytest
```
*Verification: 127/127 automated companion tests pass alongside 75/75 Java JUnit tests.*

---

## 3. Capability Registry (94 Total Capabilities)

The Bridge dynamically exposes its complete feature set at runtime via `GET /api/v1/capabilities`:

| Category | Count | Security Level | Description |
| :--- | :---: | :---: | :--- |
| **BENCHMARK** | 1 | READ_ONLY | Statistical performance regression detection across commits |
| **DIAGNOSTICS** | 9 | READ_ONLY | Event ring buffer, live C2S/S2C packet & render frametime mixins, `LiveLogSentinel` error buffer, live JVM mixin inspector |
| **DOCTOR** | 2 | READ_ONLY / ADMIN | Multi-point environment diagnostics and automatic non-destructive self-repair |
| **GUI** | 8 | READ_ONLY / MUTATING_TEST | Semantic `screen_type` & delta inspection, semantic `gui/act` + `slot_deltas`, coordinate `gui/mouse` (`CLICK`/`SCROLL` + Shift/Ctrl), Set-of-Mark cropped screenshots |
| **INSPECTION** | 5 | READ_ONLY | 1.21.1 Data Components, item diffs, dynamic registries, container components, and tag hierarchies |
| **INVENTORY** | 4 | READ_ONLY / MUTATING_TEST | Inventory state, equip, hotbar selection, `give` with `components_snbt` |
| **MEMORY** | 2 | READ_ONLY / ADMIN | Persistent technical memory and empirical evidence records |
| **MOD_INTEGRATION** | 2 | READ_ONLY / MUTATING_TEST | Safe reflection integration for Accessories & Trinkets |
| **OBSERVATION** | 2 | READ_ONLY | Screenshot capture and game chat inspection |
| **PLAYER_CONTROL** | 15 | READ_ONLY / MUTATING_TEST | Gaze angles, movement, `doItemUse`-aligned `USE` (with `sneak`), damage, health, world join/leave, key presses |
| **SAFETY** | 1 | READ_ONLY | Instant emergency stop releasing all held inputs |
| **STUDIO** | 8 | READ_ONLY / MUTATING_TEST / ADMIN | Live Iris shader reload + parsed GLSL errors, MSE/PSNR/luma/clipping image diff, live resource/datapack reload, remapped mod HotSwap & project scaffolding |
| **TESTING** | 12 | MUTATING_TEST / READ_ONLY | Atomic `pipeline/run` + `wait_for`, `ServerTickManager` freeze/step/sprint/rate control, fixtures, assertions, temporal snapshots, record & replay |
| **TRACER** | 2 | MUTATING_TEST | Correlated multi-mod interaction tracing and causality synthesis |
| **WORLD_INTERACTIONS** | 7 | MUTATING_TEST | In-memory world/player checkpoints & instant rollback, block mining/placing/interaction (`sneak`), single & batched server commands |
| **WORLD_PERCEPTION** | 14 | READ_ONLY | Canonical BlockState properties, Transfer API (`ItemStorage.SIDED`) & BlockEntity NBT inspection, region scans, raycasts, entity tracking |

### New Universal Capabilities in Bridge 5.1, 5.0 & 4.2
- **Live Creative Studio (5.1):** `StudioHandler` (`/api/v1/studio/*` + `mc_studio` MCP tool + `studio.py`) enables scaffolding compilable Fabric 1.21.1 mods, Iris 1.8.14 shaders, resource packs, and datapacks; live Iris shader reloads & option overrides with `GlslErrorParser`; quantitative `ImageDiffAnalyzer` (`mse`, `psnr_db`, luma/clipping, diff overlay PNG) & A/B look-dev loops; live `client.reloadResources()` & `server.reloadResources()`; plus JDK 21 Gradle `remapJar` builds and incremental JDWP HotSwap (`run_mod_dev_cycle`).
- **Token-Minimal Router MCP & Delta Wire Mode (5.0):** 9 Router tools (`mc_lifecycle`, `mc_player`, `mc_world`, `mc_gui`, `mc_pipeline`, `mc_diagnose`, `mc_testing`, `mc_studio`, `mc_schema`), `<6.5 KB` schema footprint, on-demand `mc_schema`, `?non_empty=true`/`?compact=true`/`?fields=...`/`?since_rev=N`, and `_compact_dumps` (>90% token reduction; `BRIDGE_MCP_MODE=legacy` restores the 58 legacy tool names).
- **Atomic Pipelines + `wait_for` (5.0):** `POST /api/v1/pipeline/run` executes commands, block/GUI interactions, deterministic `wait_for`, `save_as`, assertions, and automatic `checkpoint_box` rollback in 1 request.
- **Semantic GUI Control & Set-of-Mark Cropped Screenshots (5.0):** `POST /api/v1/gameplay/gui/act` resolves `tooltip~=`, `text~=`, `widget:index=`, `slot:item=`, `slot:`, and `xy:` selectors + `slot_deltas`; `POST /api/v1/gameplay/screenshot` supports `crop="gui"`, `annotate=True`, and `grid=True`.
- **Live Mixin, Frametime, Packet & Exception Telemetry (5.0):** `FrametimeRenderMixin`, `ClientConnectionPacketMixin`, `LiveLogSentinel` (`/api/v1/diagnostics/errors` + piggybacked `live_errors`), and `LiveMixinInspector` (`/api/v1/diagnostics/mixins`).
- **World Checkpoints, Tick Time-Machine, Warm-Standby & JDWP HotSwap (5.0):** In-memory delta checkpoints (`/api/v1/world/checkpoint` + `/rollback`), `ServerTickManager` control (`/api/v1/testing/tick`), warm-standby watchdog, and `127.0.0.1` JDK 21 HotSwap.
- **Fabric Transfer API & BlockEntity NBT:** `/api/v1/world/container/inspect` and `/api/v1/world/block-entity/inspect` fall back to `ItemStorage.SIDED.find(...)` (`side` optional or auto-probed) and optionally return full server BlockEntity NBT (`nbt_snbt` + structured JSON `nbt`), including non-container block entities (e.g., Beacons).
- **True Block Interaction (`interactBlock` + `sneak`):** `POST /api/v1/gameplay/block/interact` (`x`, `y`, `z`, `face`, `hand`, `sneak`, `inside_block`) and `POST /api/v1/gameplay/action` (`USE` mirroring `MinecraftClient.doItemUse()` with optional `sneak`).
- **Canonical BlockState Properties:** `LiveMinecraftAdapter.inspectBlock` uses `Property.name(value)` (`StringIdentifiable.asString()`) so mod enums serialize canonically (e.g. `"center"`).
- **Universal Mod GUI Inspection & Mouse Control:** `GET /api/v1/gameplay/gui` recursively collects nested `ParentElement` widgets (`depth`), widget tooltips, `screen_width`/`screen_height`, and `HandledScreen` layout coordinates (`gui_left`, `gui_top`, `background_width`, `background_height`). `POST /api/v1/gameplay/gui/mouse` dispatches `CLICK`, `PRESS`, `RELEASE`, `SCROLL`, and `MOVE` with synthetic Shift/Ctrl modifier injection (`InputUtilModifierMixin`).
- **1.21.1 Item Data Components SNBT:** `components_snbt` on `ItemStackSummary` (`inventory`, `state`, `gui`) and `POST /api/v1/gameplay/inventory/give`.
- **Keep-Alive & Batch Commands:** Persistent `httpx.Client` session in `BridgeClient`, direct command `feedback`/`command_success`/`command_result` on `POST /api/v1/gameplay/command`, and high-throughput `POST /api/v1/gameplay/commands/batch`.

---

## 4. Professional Agent Skills

The Bridge provides 6 standardized agent skills located in `skills/` and deployed to `~/.gemini/config/skills/`:

### 1. `minecraft-mod-debugger`
- **Purpose:** Crash & exception triage, event listener tracking, network packet anomalies.
- **Evidence Tiers:** Directly classifies findings into `CONFIRMED` (stacktrace/exception verified), `PROBABLE` (correlated events/ticks), or `HYPOTHETICAL` (plausible leads).
- **Core MCP Calls:** `mc_diagnose(action="errors"|"events"|"root_cause")`.

### 2. `minecraft-fabric-test-engineer`
- **Purpose:** Atomic `mc_pipeline` execution with `auto_rollback`, tick freeze/step control, record & replay, and repeatability scoring.
- **Core MCP Calls:** `mc_pipeline`, `mc_testing(action="tick_control"|"run_scenario"|"record"|"replay")`.

### 3. `minecraft-performance-profiler`
- **Purpose:** Live frametime jitter (`FrametimeRenderMixin`), MSPT/TPS profiling, GC pause churn, and JFR hotspot analysis.
- **Core MCP Calls:** `mc_diagnose(action="frametimes"|"ticks"|"regression")`.

### 4. `minecraft-mixin-inspector`
- **Purpose:** Live JVM SpongeMixin inspection (`LiveMixinInspector`), `@Overwrite`/`@Redirect` collision audits, and mod tracing.
- **Core MCP Calls:** `mc_diagnose(action="mixins"|"mod_conflicts"|"trace_begin")`.

### 5. `minecraft-bridge-doctor`
- **Purpose:** Automated toolchain verification (JDK 21, Python 3.11+, Fabric Loom, Prism testbed, warm-standby/JDWP) and non-destructive repairs.
- **Core MCP Calls:** `mc_diagnose(action="doctor"|"repair")`, `mc_lifecycle`.

### 6. `minecraft-release-verifier`
- **Purpose:** 6-gate release gatekeeper ensuring 100% test pass rate, empirical evidence, and zero regressions before delivery.
- **Core MCP Calls:** `mc_lifecycle(action="status")`, `mc_pipeline`, `mc_diagnose(action="store_evidence")`.

---

## 5. Model Context Protocol (MCP) Integration

The native Router MCP server provides minimal schema overhead and compact JSON wire serialization by default (set `BRIDGE_MCP_MODE=legacy` to opt into the 58 legacy tool names).

### Configuration (`mcpServers` in agent configuration):
```json
{
  "mcpServers": {
    "minecraft-bridge": {
      "command": "uv",
      "args": [
        "--directory",
        "<path-to-repo>/bridge-companion",
        "run",
        "--no-sync",
        "python",
        "-m",
        "bridge_companion.mcp_server"
      ]
    }
  }
}
```

### Dynamic Schema & Capability Discovery:
Agents query concise per-domain parameter schemas at runtime:
```python
# MCP Tool: mc_schema(domain="gui")
# HTTP: GET /api/v1/capabilities
```

### Native MCP Resources:
- `minecraft://status`: Live lifecycle, process PID, warm-standby TTL, and adapter type (`LIVE` or `MOCK`).
- `minecraft://capabilities`: Full registry of 94 capabilities with security levels and parameters.
- `minecraft://memory`: Summary of technical memory and empirical evidence records.
- `minecraft://events`: Recent 50 Fabric events from the ring buffer.
- `minecraft://metrics`: Live frametimes, MSPT, and tick history.
- `minecraft://manifest`: Full `bridge-agent-manifest.json` schema.

### Native MCP Prompts:
- `diagnose_mod_issue(mod_id, error_description)`
- `generate_component_test(item_id, component_type)`
- `benchmark_regression_check(baseline_commit, current_commit)`
- `doctor_health_check()`
- `verify_release_candidate(mod_version)`

---

## 6. Advanced Technical Workflows & Concrete Examples

### 6.1 Environment Diagnostics & Auto-Repair (Bridge Doctor)
```python
from bridge_companion.client import BridgeClient

client = BridgeClient(base_url="http://127.0.0.1:28888")

# 1. Run diagnostic
doc_report = client.diagnose_environment(check_network=True)
print(f"Bridge Health: {doc_report.overall_status}")
for check in doc_report.checks:
    print(f"  [{check.status}] {check.name}: {check.message}")

# 2. If degraded, apply automatic non-destructive repair
if doc_report.overall_status != "HEALTHY":
    repair_res = client.repair_environment(targets=["sync_skills", "testbed_token", "testbed_options"])
    print(f"Repairs applied: {repair_res.succeeded}/{repair_res.total_attempted}")
```

### 6.2 Root-Cause Analysis with Evidence Tiers
```python
# Triangulate crash or logic error
report = client.analyze_root_cause(
    raw_stacktrace="""java.lang.NullPointerException: Cannot invoke ItemStack.getItem() because stack is null
        at com.example.mod.item.CustomStaff.use(CustomStaff.java:38)
        at net.minecraft.entity.player.PlayerEntity.useItem(PlayerEntity.java:1200)""",
    logs=["[INFO] Server tick started", "[ERROR] Exception during player item use"],
    git_diff_summary="Modified CustomStaff.java: removed null check on held item stack"
)

print(f"Overall Confidence: {report.overall_confidence}")  # CONFIRMED
for finding in report.findings:
    print(f"[{finding.confidence}] {finding.title}")
    print(f"  Fix: {finding.recommended_fix}")
```

### 6.3 Mod Conflict & Mixin Collision Auditing
```python
conflict_report = client.analyze_mod_conflicts()
print(f"Conflicts found: {conflict_report.conflicts_found} (Critical: {conflict_report.critical_count})")
for conflict in conflict_report.conflicts:
    print(f"[{conflict.severity}] {conflict.conflict_type} on {conflict.target_element}")
    print(f"  Resolution: {conflict.resolution}")
```

### 6.4 Record & Replay with Non-Determinism Repeatability Scoring
```python
from bridge_companion.testing_models import TestFixtureSetupRequest, AssertionRequest
from bridge_companion.record_replay import RecordedAction

# 1. Record scenario
recording = client.record_scenario(
    name="scenario_gold_apple_eat",
    fixture=TestFixtureSetupRequest(
        fixture_id="apple_eat_fix",
        player_health=10.0,
        player_hunger=15,
        clear_inventory=True
    ),
    actions=[
        RecordedAction(step_index=0, offset_ms=0, action_type="COMMAND", parameters={"command": "/give @p golden_apple 1"}),
        RecordedAction(step_index=1, offset_ms=100, action_type="EQUIP", parameters={"source_slot": 0, "destination": "MAIN_HAND"}),
        RecordedAction(step_index=2, offset_ms=250, action_type="INPUT", parameters={"forward": 0.0, "duration_ms": 1600}),
    ],
    assertions=[
        AssertionRequest(target="player.health", expected_value="14.0")
    ]
)

# 2. Replay scenario in quarantined testbed
replay = client.replay_scenario(
    recording_id=recording.recording_id,
    tolerance_ms=150,
    strict_state_check=True
)

print(f"Replay Success: {replay.success}")
print(f"Repeatability Score: {replay.repeatability_score} ({replay.classification})")
```

### 6.5 Smart Test Synthesis from Java Source
```python
java_code = """
public class EmeraldBladeItem extends Item {
    public static final Item EMERALD_BLADE = register(new Item(new Item.Settings().maxDamage(500)));
}
"""
test_report = client.generate_smart_tests(
    java_source_code=java_code,
    mod_id="emerald_mod",
    file_path="EmeraldBladeItem.java"
)

print(f"Generated {test_report.total_generated} deterministic test cases:")
for t in test_report.tests:
    print(f"  [{t.test_type}] {t.name}")
    for a in t.assertions:
        print(f"    Assert: {a.target} {a.operator} {a.expected_value}")
```

### 6.6 Performance Regression Finder
```python
from bridge_companion.regression_finder import PerformanceProfile

baseline = PerformanceProfile(build_id="commit_100", mean_fps=140.0, p1_low_fps=95.0, mean_mspt=12.0)
target = PerformanceProfile(build_id="commit_101", mean_fps=105.0, p1_low_fps=55.0, mean_mspt=24.5)

perf_report = client.find_performance_regressions(baseline_profile=baseline, target_profile=target)
print(f"Verdict: {perf_report.verdict}")  # REGRESSION_DETECTED
for metric in perf_report.regressed_metrics:
    print(f"  Regressed: {metric}")
for cause in perf_report.hypothesized_causes:
    print(f"  Evidence: {cause}")
```

### 6.7 Technical Memory & Empirical Evidence Storage
```python
client.store_evidence(
    claim="Emerald Blade durability decrements by 1 on mob attack",
    evidence_type="TEST_ASSERTION",
    data={"item_id": "emerald_mod:emerald_blade", "initial_damage": 0, "final_damage": 1},
    status="CONFIRMED",
    commit_hash="a1b2c3d"
)

# Query historical evidence
evs = client.query_technical_memory(query="Emerald Blade", limit=10)
print(f"Retrieved {len(evs['evidence'])} verified evidence records.")
```

---

## 7. Verification Evidence & Quality Proof

Every subsystem of the Minecraft Engineering Bridge 5.1 is verified with automated JUnit, pytest, and Ruff lint checks:

### 7.1 Java Mod Unit Test Suite (JUnit 5)
- **Status:** **100% Passing** (75/75 tests executed successfully)
- **Test Modules:**
  - `net.engineeringbridge.BridgeServerTest` (11 tests)
  - `net.engineeringbridge.Bridge50Test` (6 tests)
  - `net.engineeringbridge.Bridge51StudioTest` (4 tests)
  - `net.engineeringbridge.DiagnosticsAndInspectionTest` (9 tests)
  - `net.engineeringbridge.GameplayTest` (22 tests)
  - `net.engineeringbridge.WorldPerceptionTest` (17 tests)
  - `net.engineeringbridge.StabilityAndStressTest` (6 tests)

### 7.2 Python Companion Test Suite (Pytest)
- **Status:** **100% Passing** (127/127 tests executed cleanly across `test_bridge_5_1_studio.py` incl. genuine Gradle JDK 21 `remapJar` build & incremental HotSwap cache, `test_bridge_5_0.py` incl. live JDK 21 loopback JDWP HotSwap, `test_cli.py`, `test_mcp_server.py`, `test_bridge_doctor.py`, `test_root_cause_and_conflicts.py`, `test_record_replay.py`, `test_smart_test_generator.py`, `test_regression_finder.py`, `test_client_integration.py`, `test_diagnostics_and_testing.py`, `test_gameplay.py`, `test_world_perception.py`, `test_resilience.py`, `test_world_management.py`, `test_profiler.py`, `test_benchmark_engine.py`, `test_models.py`, `test_graphics_control.py`, and `test_telemetry.py`).

### 7.3 Safety & Quarantine Guarantee
- **Productive Worlds:** Productive user worlds and active sessions are guaranteed **100% untouched and protected**.
- **Window Safety:** Background tests run strictly in windowed mode (`fullscreen: false`) without mouse or keyboard focus interference.
- **Loopback Enforcement:** All network servers bind strictly to `127.0.0.1`.
