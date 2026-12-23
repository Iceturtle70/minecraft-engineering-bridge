---
name: minecraft-fabric-test-engineer
description: Automated 7-phase deterministic test engineering and scenario verification for Minecraft Fabric 1.21.1 mods. Generates unit/integration tests from Data Components and handles record & replay.
---

# Minecraft Fabric Test Engineer Skill (Bridge 4.1)

Authoritative test engineering skill for autonomous agents authoring, generating, and running tests for Minecraft Fabric 1.21.1 mods.

## Activation Criteria
Activate this skill whenever:
- Designing or implementing automated unit, integration, or E2E tests for Fabric mods.
- Testing Minecraft 1.21.1 typed Data Components (`minecraft:custom_data`, enchantments, max_damage).
- Recording or replaying deterministic gameplay test scenarios.
- Evaluating empirical assertions against live game state without manual intervention.

## Prerequisites
- Bridge 4.1 companion installed with `pytest`.
- Compiled Java mod jar in `build/libs`.
- Designated testbed: `Engineering_Autonomous_Test_World` (NEVER touch productive worlds).

## Standard 7-Phase Test Protocol

Every deterministic test scenario MUST follow all 7 phases:
1. **Preflight:** Verify Bridge `/api/v1/health` is UP and adapter is in valid test world.
2. **Temporal Snapshot:** Capture pre-state snapshot (`/api/v1/testing/snapshot`).
3. **Fixture Setup:** Inject player health, hunger, inventory, and blocks (`/api/v1/testing/fixture/setup`).
4. **Action:** Execute discrete, non-blocking player action (input, item use, GUI click, block mine).
5. **Assertion:** Evaluate typed assertions against game state (`/api/v1/testing/assert`).
6. **Evidence Capture:** Store trace, final snapshot, and event delta in technical memory.
7. **Cleanup:** Restore player state and reset modified blocks (`/api/v1/testing/fixture/cleanup`).

## Smart Test Generation & Record/Replay Workflows

### Synthesize Tests from Java Source
```python
# MCP Tool: minecraft_generate_tests
report = client.generate_smart_tests(
    java_source_code=mod_source_code,
    mod_id="my_fabric_mod"
)
```

### Record Scenario for Continuous Regression Testing
```python
# MCP Tool: minecraft_record_scenario
recording = client.record_scenario(
    name="test_diamond_axe_chop",
    fixture=fixture_request,
    actions=[
        {"offset_ms": 0, "action_type": "EQUIP", "parameters": {"source_slot": 0, "destination": "MAIN_HAND"}},
        {"offset_ms": 200, "action_type": "INPUT", "parameters": {"forward": 1.0, "duration_ms": 150}},
    ],
    assertions=[
        {"target": "player.main_hand.item_id", "expected_value": "minecraft:diamond_axe", "operator": "EQUALS"}
    ]
)
```

### Replay Scenario & Verify Non-Determinism
```python
# MCP Tool: minecraft_replay_scenario
replay = client.replay_scenario(
    recording_id=recording.recording_id,
    tolerance_ms=150,
    strict_state_check=True
)
assert replay.classification == "DETERMINISTIC"
```
