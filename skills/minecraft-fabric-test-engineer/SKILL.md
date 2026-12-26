---
name: minecraft-fabric-test-engineer
description: Automated 7-phase deterministic test engineering, atomic pipelines, semantic GUI verification, Set-of-Mark cropped screenshots, world checkpoints, tick time-machine control, and record & replay for Fabric 1.21.1 mods.
---

# Minecraft Fabric Test Engineer Skill (Bridge 5.1)

Authoritative test engineering skill for autonomous agents authoring, generating, and running token-minimal tests for Minecraft Fabric 1.21.1 mods, shaders, resource packs, and data packs.

## Activation Criteria
Activate this skill whenever:
- Designing or running unit, integration, or live E2E tests for Fabric mods.
- Testing complex mod GUIs, filters, priorities, or 1.21.1 Data Components (`components_snbt`).
- Iterating live on Fabric mods, Iris shaders, resource packs, or datapacks (`mc_studio`).
- Needing fast atomic setup/action/assert/rollback or deterministic tick freeze/step control.
- Recording or replaying deterministic gameplay scenarios.

## Prerequisites
- Bridge 5.1 companion installed with `pytest` and JDK 21.
- Designated testbed: `Engineering_Autonomous_Test_World` (NEVER touch productive worlds).

## Token-Minimal Bridge 5.1 Protocol
Prefer atomic single-call pipelines (`mc_pipeline`), live creative studio cycles (`mc_studio`), and compact wire mode over chattier multi-turn polling:
1. **Atomic Pipeline (`mc_pipeline`):** Execute setup `command`s, `interact_block`, `gui_open`, semantic `gui_act` (`tooltip~=`, `text~=`, `widget:index=`, `slot:item=`, `slot:`, `xy:`), `wait_for` (`ticks`, `screen_open`, `block_id`, `container_contains`, `inventory_contains`), `save_as`, and `assert` with `checkpoint_box` + `auto_rollback: true`.
2. **Delta & Compact Reads:** Pass `non_empty=True, compact=True, since_rev=N` when polling `get_gui_state`, `get_player_inventory`, `get_player_state`, or `inspect_container`.
3. **In-Memory Checkpoints & Rollback (`mc_world` `checkpoint`/`rollback`):** Restore region blocks, BlockEntity NBT, and player inventory in milliseconds.
4. **Tick Time-Machine (`mc_testing` `tick_control`):** Freeze ticks (`FREEZE`), advance deterministically (`STEP` / `SPRINT`), adjust `RATE`, and resume (`UNFREEZE`).
5. **Visual GUI & Look-Dev Inspection (`mc_gui` / `mc_studio`):** Capture Set-of-Mark GUI screenshots (`crop="gui", annotate=True, grid=True`), run shader A/B look-dev diffs (`mc_studio(action="shader_ab_test")`), and run `mc_studio(action="mod_cycle")` after building/HotSwapping mods.

## Smart Test Generation & Record/Replay Workflows

```python
# Router MCP: mc_testing(action="generate_tests")
report = client.generate_smart_tests(java_source_code=mod_source_code, mod_id="my_fabric_mod")

# Router MCP: mc_testing(action="record" | "replay")
replay = client.replay_scenario(recording_id=recording.recording_id, tolerance_ms=150, strict_state_check=True)
assert replay.classification == "DETERMINISTIC"
```
