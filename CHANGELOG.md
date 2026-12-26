# Changelog — Minecraft Engineering Bridge

All notable changes to the Minecraft Engineering Bridge platform will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

---

## [5.1.0] — 2026-12-26

### Added
- **Live Creative Studio HTTP Endpoints (`StudioHandler` on `/api/v1/studio/*`):**
  - `GET /api/v1/studio/shader/status` and `POST /api/v1/studio/shader/reload` backed by `LiveShaderDriver` (Iris `1.8.14+mc1.21.1` reflection for `IrisConfig`, `PipelineManager`, `ShaderPackOptionQueue`, option overrides, `reset_options`, compile timing `compile_ms`, `fallback_to_vanilla` detection) and pure-JDK `GlslErrorParser` (Iris shader headers, NVIDIA `0(line)`, Mesa `ERROR: 0:line`, and `file.fsh:line`).
  - `POST /api/v1/studio/image/diff` backed by pure-JDK `ImageDiffAnalyzer` (`BufferedImage` MSE, PSNR dB, mean abs diff, changed pixels %, Rec.709 mean luma, highlight/shadow clipping %, and optional amplified diff overlay PNG).
  - `GET /api/v1/studio/packs`, `POST /api/v1/studio/resourcepack/apply`, and `POST /api/v1/studio/datapack/reload` backed by `LivePackDriver` (`ResourcePackManager` + `GameOptions.refreshResourcePacks` + off-thread `client.reloadResources()` / `server.reloadResources()` + new `LiveErrorRingBuffer` / missing texture extraction).
- **Python Companion Studio Orchestrator (`studio.py` & `studio_models.py`):**
  - Added 6 `BridgeClient` methods (`get_studio_shader_status`, `reload_studio_shader`, `diff_studio_images`, `list_studio_packs`, `apply_studio_resourcepacks`, `reload_studio_datapacks`).
  - Implemented sandboxed workspace path containment (`resolve_studio_path`, `DEFAULT_ALLOWED_ROOTS`, `StudioSecurityError`), `.bridge_studio_managed.json` tracking, pure-Python `write_rgba_png`, `validate_pack_json_files`, `scaffold_project` (`shader`, `resourcepack`, `datapack`, and genuine Gradle Loom 1.21.1 `mod` templates), `sync_and_reload_shader`, `run_shader_ab_test`, `sync_and_reload_resourcepack`, `sync_and_reload_datapack`, `parse_gradle_javac_errors`, JDK 21-verified `build_mod_project` (`remapJar`/`compileJava`/`build`), incremental `hotswap_mod_project` with `.bridge_hotswap_cache.json` + structural signature detection, `deploy_dev_mod`/`uninstall_dev_mod`/`studio_cleanup`, `run_mod_dev_cycle`, and `prepare_runclient_dev_bridge`.
- **9th Router MCP Tool (`mc_studio`):** Added `mc_studio` + `DOMAIN_SCHEMAS["studio"]` (15 actions) within `<6.5 KB` total Router schema budget (`BRIDGE_MCP_MODE=legacy` unchanged).

### Changed
- Expanded `CapabilityRegistry` and `bridge-agent-manifest.json` from **86** to **94** capabilities across **16** categories (added `STUDIO`: 8 capabilities) and bumped Bridge version to `5.1.0` (`minecraft-bridge-mod-5.1.0.jar`).
- Updated `BridgeDoctor` checks (`mod_version=5.1.0`, `total >= 94`), docs, and all 6 synced skills.
- Expanded automated test suite to **202 tests** (75 JUnit 5 Java tests incl. `Bridge51StudioTest` + 127 Pytest Python tests incl. `test_bridge_5_1_studio.py` and `test_cli.py`).

---

## [5.0.0] — 2026-12-26

### Added
- **Token-Minimal Domain-Router MCP Server & Compact Wire Mode:** Consolidated the default MCP tool surface into 8 compact router tools (`mc_lifecycle`, `mc_player`, `mc_world`, `mc_gui`, `mc_pipeline`, `mc_diagnose`, `mc_testing`, `mc_schema`), reducing up-front MCP tool schemas to <5 KB with on-demand `mc_schema(domain)` discovery and `_compact_dumps` (>90% payload reduction on multi-slot GUI/inventory JSON). Preserved all 58 legacy tool names via opt-in `BRIDGE_MCP_MODE=legacy` (`mcp_legacy.py`).
- **Atomic Execution Pipeline Engine (`POST /api/v1/pipeline/run`):** Executes multi-step commands, interactions, GUI actions, tick-synchronized `wait_for` (`ticks`, `screen_open`, `screen_closed`, `block_id`, `block_property`, `container_contains`, `inventory_contains`, `event`), variable `save_as` bindings, inline assertions, and automatic `checkpoint_box` rollback in one loopback request (`PipelineEngine` + `PipelineHandler`).
- **Semantic GUI Control & Delta State Revisioning:** Added `POST /api/v1/gameplay/gui/act` resolving semantic selectors (`tooltip~=`, `text~=`, `widget:index=`, `slot:item=`, `slot:`, `xy:`) directly to coordinates and returning `slot_deltas` + `tooltip_after`. Extended `GET /api/v1/gameplay/gui`, `state`, `inventory`, and `world/container/inspect` with semantic `screen_type` (`Registries.SCREEN_HANDLER`), `?non_empty=true`, `?compact=true`, `?fields=...`, and `?since_rev=N` (`StateRevisionTracker`).
- **Set-of-Mark GUI Screenshots:** Extended `POST /api/v1/gameplay/screenshot` with `crop="gui"`, `crop_margin`, `annotate`, `annotate_empty_slots`, and `grid` (`ScreenshotImageProcessor`), returning cropped PNG dimensions, `scale_factor`, and interactive `legend` tags (`W*`, `S*`).
- **Live Mixin, Frametime, Packet & Exception Telemetry:** Wired `FrametimeRenderMixin` (`MinecraftClient.render`), `ClientConnectionPacketMixin` (`send`/`channelRead0`), real client tick timing & chunk BlockEntity counts, `LiveLogSentinel` (Log4j2 appender + deduplicated `LiveErrorRingBuffer` with piggybacked `live_errors`), `GET /api/v1/diagnostics/errors`, and `GET /api/v1/diagnostics/mixins` (`LiveMixinInspector` reading live `MixinProcessor` configs even when ModernFix clears `ClassInfo.cache`).
- **In-Memory World Checkpoints & Tick Time-Machine:** Added `POST /api/v1/world/checkpoint`, `POST /api/v1/world/rollback`, `GET /api/v1/world/checkpoints`, and `POST /api/v1/testing/tick` (`ServerTickManager` `STATUS|FREEZE|UNFREEZE|STEP|SPRINT|RATE`).
- **Warm-Standby Test Instance & Loopback JDWP HotSwap:** Added `warm_standby` idle/conflict watchdog in `lifecycle.py` and loopback-only (`127.0.0.1`) JDK 21 JDI live class reloading (`hotswap.py` + `LoopbackJdwpHotSwapper.java` + `configure_test_jdwp` with `.bak` backup).

### Changed
- Decomposed monolithic live adapter internals into modular drivers under `bridge-mod/.../adapter/live/` (`LiveThreadExecutor`, `LiveCommandDriver`, `LiveGuiDriver`, `LiveScreenshotDriver`, `LiveWorldCheckpointDriver`).
- Expanded `CapabilityRegistry` to **86** capabilities across 15 categories and upgraded all manifests, schemas, `BridgeDoctor` checks, skills, and documentation to `5.0.0` (`minecraft-bridge-mod-5.0.0.jar`).
- Expanded automated test suite to **190 tests** (71 JUnit 5 Java tests + 119 pytest Python tests) plus verified live Fabric 1.21.1 E2E runs (`1.21.1-engineering-test`).

---

## [4.2.0] — 2026-12-25

### Added
- **Fabric Transfer API (`ItemStorage.SIDED`) & Server BlockEntity NBT:** `GET /api/v1/world/container/inspect` and `GET /api/v1/world/block-entity/inspect` fall back to `ItemStorage.SIDED.find(...)` (with optional `side` parameter or automatic `null` + `Direction` probing) and return `storage_source`, `storage_side`, structured JSON `nbt`, and `nbt_snbt` (including non-container block entities such as Beacons). Verified live against Vanilla chests/barrels/beacons, `toms_storage:inventory_connector`, `storagedrawers`, and `betterfurnacesreforged`.
- **Direct Block Interaction & `doItemUse`-Aligned `USE` (`sneak` support):** Added `POST /api/v1/gameplay/block/interact` (`x`, `y`, `z`, `face`, `hand`, `sneak`, `inside_block`) and MCP tool `minecraft_interact_block`. Upgraded `performPlayerAction("USE")` to mirror `MinecraftClient.doItemUse()` (`interactEntity` -> `interactBlock` -> `interactItem`) with `sneak` support.
- **Universal Mod GUI Inspection & Coordinate Mouse Control:** Extended `GET /api/v1/gameplay/gui` with recursive `ParentElement.children()` widget collection (`depth`), widget tooltips (plus narration/mod-field fallbacks), `screen_width`/`screen_height`, and `HandledScreen` layout coordinates (`gui_left`, `gui_top`, `background_width`, `background_height` via `HandledScreenAccessor` mixin). Added `POST /api/v1/gameplay/gui/mouse` (`x`, `y`, `button`, `action` `CLICK|PRESS|RELEASE|SCROLL|MOVE`, `scroll_delta`, `horizontal_delta`, `shift`, `ctrl`) backed by `InputUtilModifierMixin` and MCP tool `minecraft_gui_mouse`.
- **1.21.1 Item Data Components SNBT Read & Give:** Added `components_snbt` serialization on `ItemStackSummary` (`get_inventory`, `get_state`, `get_gui_state`) and full `components_snbt` parsing (`[...]` and `{...}` round-trip) on `POST /api/v1/gameplay/inventory/give`.
- **Keep-Alive `BridgeClient` & Batch Command Execution:** Added persistent Keep-Alive `httpx.Client` pooling (`with BridgeClient() as client:`), direct server command `feedback`/`command_success`/`command_result` on `POST /api/v1/gameplay/command`, and high-throughput `POST /api/v1/gameplay/commands/batch` (with 1 MB `SecurityFilter` limit, client auto-chunking, and MCP tool `minecraft_execute_commands_batch`).
- **World Perception & Capability Registry Expansion:** Added MCP perception tools (`minecraft_inspect_block`, `minecraft_inspect_container`, `minecraft_inspect_block_entity`) bringing the MCP server to 58 tools, and registered `world.block.interact`, `world.command.batch`, and `gui.mouse.interact` bringing the capability registry to 79 capabilities.

### Fixed
- **Canonical BlockState Properties:** `LiveMinecraftAdapter.inspectBlock` now serializes property values via `Property.name(value)` (`StringIdentifiable.asString()`) so mod enum properties report canonical lowercase names (e.g., `pos: "center"` instead of `"CENTER"`).
- **Strict Pure-JDK JSON Handling:** Added `SimpleJsonParser` in `bridge-mod` so strings containing `[...]`, escaped quotes, or arbitrary `components_snbt` / batch command arrays parse reliably without external JSON dependencies on the standalone server classpath.
- **MCP Token Refresh Reuse:** Cached MCP `BridgeClient` automatically refreshes when the `.bridge_token` changes across live restarts.

### Changed
- Bumped `bridge-mod` and `bridge-companion` to `4.2.0` (`minecraft-bridge-mod-4.2.0.jar`).
- Expanded test suite to 172 automated tests (65 JUnit 5 Java tests + 107 pytest Python tests) plus verified live Fabric 1.21.1 E2E runs (`1.21.1-engineering-test`).

---

## [4.1.0] — 2026-11-08

### Added
- **Complete 76-Capability Matrix:** Verified and registered across 9 security categories (`READ_ONLY`, `MUTATING_TEST`, `ADMIN`, etc.).
- **52 MCP Tools, 6 MCP Resources, 5 MCP Prompts:** Full native Model Context Protocol (MCP) server implementation for Antigravity, Codex, and external agents.
- **6 Specialized Agent Skills:**
  - `minecraft-mod-debugger`: Autonomous crash triage and root-cause analysis.
  - `minecraft-fabric-test-engineer`: 7-phase deterministic test execution and replay.
  - `minecraft-performance-profiler`: Tick MSPT, frametime jitter, and GC regression detection.
  - `minecraft-mixin-inspector`: Bytecode analysis and injection collision auditor.
  - `minecraft-bridge-doctor`: 11-step environment diagnostics and self-repair.
  - `minecraft-release-verifier`: 6-gate release verification and empirical evidence recorder.
- **Data Component Supremacy:** Fully typed inspection for Minecraft 1.21.1 Data Components (`minecraft:custom_data`, `minecraft:enchantments`, `minecraft:custom_name`, `minecraft:lore`, etc.).
- **Record & Replay Engine:** Deterministic test scenario capture and replay with repeatability scoring.
- **Smart Test Generator:** Automated JUnit 5 and integration test generation from Java source code and Data Components.
- **Technical Memory Engine:** Persistent empirical proof storage for cross-session agent grounding.

### Fixed
- **Manifest Synchronization:** Resolved array truncation in `bridge-agent-manifest.json` ensuring all 76 capabilities are fully declared.
- **Dynamic JAR Resolution:** Fixed hardcoded JAR version references in `lifecycle.py` to deploy `minecraft-bridge-mod-4.1.0.jar`.
- **MCP Client Compatibility:** Added missing `get_inventory` alias in `client.py` and fixed integer slot coercion in `minecraft_inspect_item_components`.
- **Java Toolchain Detection:** Enhanced `BridgeDoctor._check_java` to locate JDK 21 when system PATH points to JDK 25.
- **Key Press Payload Validation:** Fixed key name mapping in `input.key.press` (`LiveMinecraftAdapter.java`) to accept standard key names and GLFW codes.
- **Assertion Target Normalization:** Extended `LiveMinecraftAdapter.java` and `MockMinecraftAdapter.java` to support both `health`/`player.health`, `hunger`/`player.hunger`, and `held_item`/`player.held_item`.
- **Dataclass Serialization in MCP:** Fixed `ScenarioReport` serialization in `minecraft_run_scenario`.
- **Status World Name Null Safety:** Resolved attribute resolution in `record_replay.py` across live status payloads.

### Changed
- Refactored `GameplayHandler.java` to allow flexible parameter names (`slot_index` and `slot`).
- Upgraded test suite coverage to 162 automated tests (60 JUnit 5 Java tests + 102 pytest Python tests), achieving 100% pass rate.

---

## [4.0.0] — 2026-11-03

### Added
- Initial Fabric 1.21.1 Engineering Bridge architecture with embedded loopback HTTP server (`127.0.0.1:28888`).
- Hybrid Perception Engine and spatial query endpoints.
- Event ring buffer and tick diagnostics telemetry.
- Prism Launcher isolated testbed integration (`1.21.1-engineering-test`).
- Basic Python companion SDK and MCP server.
