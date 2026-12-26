# Agent Capability Registry — Minecraft Engineering Bridge 5.1
**Dynamic Autonomous Agent Capability Schema & Introspection Reference**

Version: 5.1.0  
Minecraft Target: 1.21.1 (Fabric)  
Endpoint: `GET /api/v1/capabilities` | Machine Schema: [`bridge-agent-manifest.json`](bridge-agent-manifest.json)

---

## 1. Architecture & Dynamic Introspection

The Engineering Bridge exposes a dynamic Capability Registry that external AI agents can query at runtime to discover, verify, and validate available gameplay control interfaces before executing actions.

### Status Enum Lifecycle
- `IMPLEMENTED`: Code paths exist and compiled, ready for verification.
- `VERIFIED_LIVE`: Verified in an active Fabric Minecraft client instance with game rendering.
- `VERIFIED_MOCK_ONLY`: Verified through deterministic mock adapter and JUnit/Pytest integration tests.
- `UNSUPPORTED`: Not possible under current game version, environment, or mod configuration.
- `BROKEN`: Previously working capability currently reporting errors or assertion mismatches.
- `MISSING`: Known requirement identified by the agent but not yet implemented.

---

## 2. Capability Taxonomy Summary (94 Registered Capabilities across 16 Categories)

Query `GET /api/v1/capabilities` at runtime or inspect `mc_schema(domain=...)` / [`bridge-agent-manifest.json`](bridge-agent-manifest.json) for the authoritative schema of all **94 capabilities** and **9 Router MCP tools** (plus **58 Legacy MCP tools** via `BRIDGE_MCP_MODE=legacy`):

| Category | Count | Security Levels | Key Additions / Highlights in 5.0 & 5.1 |
| :--- | :---: | :--- | :--- |
| `PLAYER_CONTROL` | 15 | `READ_ONLY`, `MUTATING_TEST` | `player.action.use` (`doItemUse()` parity + `sneak`), `look`, `input`, `damage`, world lifecycle |
| `WORLD_PERCEPTION` | 14 | `READ_ONLY` | `world.container.inspect` (`side`, `include_nbt`, `non_empty`/`compact`, Transfer API), `world.block_entity.inspect`, canonical `Property.name()` |
| `TESTING` | 12 | `READ_ONLY`, `MUTATING_TEST` | `pipeline.execute`, `testing.tick.control` (`ServerTickManager`), 7-phase harness, fixtures, assertions, snapshots, record & replay |
| `DIAGNOSTICS` | 9 | `READ_ONLY` | `diagnostics.mixins.inspect` (`LiveMixinInspector`), `diagnostics.errors.query` (`LiveLogSentinel`), live render/packet mixins, root-cause & conflict audits |
| `STUDIO` | 8 | `READ_ONLY`, `MUTATING_TEST`, `ADMIN` | **5.1.0:** Live Iris shader reload + parsed GLSL errors, MSE/PSNR/luma/clipping image diff, live resource/datapack reload, remapped Fabric mod HotSwap & project scaffolding |
| `GUI` | 8 | `READ_ONLY`, `MUTATING_TEST` | `gui.semantic.act` (`slot_deltas`), `gui.screen.inspect` (`screen_type`, `since_rev`, `non_empty`/`compact`, tooltips), `gui.mouse.interact` |
| `WORLD_INTERACTIONS` | 7 | `MUTATING_TEST` | `world.checkpoint.create` & `world.checkpoint.rollback`, `world.block.mine`/`place`/`interact`, `world.command.execute`/`batch` |
| `INSPECTION` | 5 | `READ_ONLY` | 1.21.1 Data Components, item diffs, registry queries, tag inspection, container components |
| `INVENTORY` | 4 | `READ_ONLY`, `MUTATING_TEST` | `inventory.read` (`components_snbt`), `inventory.give` (`components_snbt`), `equip`, `hotbar.select` |
| `DOCTOR` | 2 | `READ_ONLY`, `ADMIN` | Multi-point environment diagnostics (`>=94` caps check) & non-destructive auto-repair |
| `MEMORY` | 2 | `READ_ONLY`, `ADMIN` | Persistent technical memory queries & evidence storage |
| `MOD_INTEGRATION` | 2 | `READ_ONLY`, `MUTATING_TEST` | Accessories & Trinkets slot inspection & safe equipping |
| `OBSERVATION` | 2 | `READ_ONLY` | Set-of-Mark cropped GUI screenshot capture & game chat reading |
| `TRACER` | 2 | `MUTATING_TEST` | Correlated multi-mod interaction traces |
| `BENCHMARK` | 1 | `READ_ONLY` | Statistical performance regression finder |
| `SAFETY` | 1 | `READ_ONLY` | `safety.emergency_stop` |

### Bridge 5.1.0 New Capabilities (`STUDIO`)

| Capability ID | Category | Security Level | Parameters | Endpoint |
| :--- | :--- | :--- | :--- | :--- |
| `studio.shader.status` | `STUDIO` | `READ_ONLY` | `(none)` | `GET /api/v1/studio/shader/status` |
| `studio.shader.reload` | `STUDIO` | `MUTATING_TEST` | `pack_name`, `enabled`, `options`, `reset_options`, `allow_mutations` | `POST /api/v1/studio/shader/reload` |
| `studio.image.diff` | `STUDIO` | `READ_ONLY` | `before_path`, `after_path`, `write_diff_image`, `diff_output_path`, `pixel_threshold` | `POST /api/v1/studio/image/diff` |
| `studio.packs.list` | `STUDIO` | `READ_ONLY` | `(none)` | `GET /api/v1/studio/packs` |
| `studio.resourcepack.apply` | `STUDIO` | `MUTATING_TEST` | `enable`, `disable`, `reload`, `allow_mutations` | `POST /api/v1/studio/resourcepack/apply` |
| `studio.datapack.reload` | `STUDIO` | `MUTATING_TEST` | `enable`, `disable`, `allow_mutations` | `POST /api/v1/studio/datapack/reload` |
| `studio.mod.hotswap` | `STUDIO` | `MUTATING_TEST` | `project_dir`, `jdwp_port`, `mapping_mode` | Companion (`hotswap_mod_project`) / JDWP |
| `studio.project.scaffold` | `STUDIO` | `ADMIN` | `kind`, `name`, `workspace_root`, `mod_id`, `author` | Companion (`scaffold_project`) |

### Bridge 5.0.0 New Capabilities

| Capability ID | Category | Security Level | Parameters | Endpoint |
| :--- | :--- | :--- | :--- | :--- |
| `gui.semantic.act` | `GUI` | `MUTATING_TEST` | `selector`, `button`, `action`, `scroll_delta`, `horizontal_delta`, `shift`, `ctrl`, `wait_ticks`, `allow_mutations` | `POST /api/v1/gameplay/gui/act` |
| `pipeline.execute` | `TESTING` | `MUTATING_TEST` | `steps`, `stop_on_error`, `checkpoint_box`, `auto_rollback`, `compact`, `allow_mutations` | `POST /api/v1/pipeline/run` |
| `world.checkpoint.create` | `WORLD_INTERACTIONS` | `MUTATING_TEST` | `checkpoint_id`, `min_x`, `min_y`, `min_z`, `max_x`, `max_y`, `max_z`, `include_player`, `allow_mutations` | `POST /api/v1/world/checkpoint` |
| `world.checkpoint.rollback` | `WORLD_INTERACTIONS` | `MUTATING_TEST` | `checkpoint_id`, `allow_mutations` | `POST /api/v1/world/rollback` |
| `testing.tick.control` | `TESTING` | `MUTATING_TEST` | `action`, `ticks`, `rate`, `wait`, `allow_mutations` | `POST /api/v1/testing/tick` |
| `diagnostics.mixins.inspect` | `DIAGNOSTICS` | `READ_ONLY` | `target`, `mod_id` | `GET /api/v1/diagnostics/mixins` |
| `diagnostics.errors.query` | `DIAGNOSTICS` | `READ_ONLY` | `since_id`, `limit` | `GET /api/v1/diagnostics/errors` |

### Selected 4.2.0 Capabilities

| Capability ID | Category | Security Level | Parameters | Endpoint |
| :--- | :--- | :--- | :--- | :--- |
| `world.block.interact` | `WORLD_INTERACTIONS` | `MUTATING_TEST` | `x`, `y`, `z`, `face`, `hand`, `sneak`, `inside_block`, `allow_mutations` | `POST /api/v1/gameplay/block/interact` |
| `world.command.batch` | `WORLD_INTERACTIONS` | `MUTATING_TEST` | `commands`, `stop_on_error`, `include_feedback`, `allow_mutations` | `POST /api/v1/gameplay/commands/batch` |
| `gui.mouse.interact` | `GUI` | `MUTATING_TEST` | `x`, `y`, `button`, `action`, `scroll_delta`, `horizontal_delta`, `shift`, `ctrl`, `allow_mutations` | `POST /api/v1/gameplay/gui/mouse` |
| `player.action.use` | `PLAYER_CONTROL` | `MUTATING_TEST` | `hand`, `duration_ms`, `sneak`, `allow_mutations` | `POST /api/v1/gameplay/action` |
| `inventory.give` | `INVENTORY` | `MUTATING_TEST` | `item_id`, `count`, `custom_name`, `lore`, `custom_data`, `components_snbt`, `allow_mutations` | `POST /api/v1/gameplay/inventory/give` |
| `world.container.inspect` | `WORLD_PERCEPTION` | `READ_ONLY` | `x`, `y`, `z`, `side`, `include_nbt` | `GET /api/v1/world/container/inspect` |
| `world.block_entity.inspect` | `WORLD_PERCEPTION` | `READ_ONLY` | `x`, `y`, `z`, `side` | `GET /api/v1/world/block-entity/inspect` |

---

## 3. JSON Wire Protocol Examples

### Discovery Request
```http
GET /api/v1/capabilities HTTP/1.1
Host: 127.0.0.1:28888
X-Bridge-Token: <session-token>
```

### Discovery Response
```json
{
  "status": "OK",
  "total": 94,
  "capabilities": [
    {
      "id": "world.block.interact",
      "name": "Interact With Block",
      "category": "WORLD_INTERACTIONS",
      "description": "Perform right-click interaction on block coordinates with face, hand, sneak, and inside_block control.",
      "security_level": "MUTATING_TEST",
      "minecraft_version": "1.21.1",
      "status": "IMPLEMENTED",
      "parameters": [
        "x",
        "y",
        "z",
        "face",
        "hand",
        "sneak",
        "inside_block",
        "allow_mutations"
      ]
    }
  ]
}
```

### CLI Introspection
```bash
bridge-cli capabilities
bridge-cli gameplay capabilities
```
