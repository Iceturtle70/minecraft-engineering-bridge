"""Native Model Context Protocol (MCP) Server for Minecraft Engineering Bridge.

Provides structured tools for external AI coding agents to discover capabilities,
control client lifecycle, load test worlds, inspect player/GUI state, execute safe actions,
interact with mod screens (e.g. Example Bridge milestones menu), inject keys, read chat HUD,
and trigger autonomous test scenarios.
"""

from __future__ import annotations

import json
import logging
import sys
from typing import Any, Dict, List, Optional

from mcp.server.mcpserver import MCPServer

from bridge_companion import lifecycle
from bridge_companion.client import BridgeClient, BridgeClientError
from bridge_companion.gameplay_engine import GameplayScenarioEngine

logger = logging.getLogger("MinecraftBridgeMCP")

server = MCPServer(
    name="minecraft-bridge",
    instructions=(
        "Autonomous Minecraft Mod Engineering & Gameplay Control Bridge 4.1. "
        "Allows full inspection, keypresses, mod GUI operation, inventory management, "
        "scenario testing, root-cause diagnosis, performance regression analysis, "
        "and record & replay within the isolated '1.21.1-engineering-test' testbed. "
        "Strictly respects safety barriers: mutating actions only in designated test worlds."
    ),
    version="4.1.0",
)


def _get_client(base_url: str = "http://127.0.0.1:28888") -> BridgeClient:
    """Create a BridgeClient with auto-discovered test token."""
    return BridgeClient(base_url=base_url)


@server.tool()
def minecraft_status() -> str:
    """Get complete lifecycle and bridge status.

    Returns test process PID, live adapter status, bridge health, and checks
    that the user's productive Minecraft instance is not in conflict.
    """
    status = lifecycle.get_lifecycle_status()
    return json.dumps(status, indent=2)


@server.tool()
def minecraft_start_instance(
    timeout_seconds: float = 90.0,
    join_world: str = "Engineering_Autonomous_Test_World",
) -> str:
    """Start isolated test instance via PrismLauncher and optionally join test world.

    Verifies the LIVE Minecraft adapter, loads the test session token, and ensures
    standard keybindings exist. Refuses to start if user is playing on productive instance.
    """
    try:
        res = lifecycle.start_test_instance(
            timeout_seconds=timeout_seconds, join_world=join_world
        )
        return json.dumps(res, indent=2)
    except (RuntimeError, TimeoutError, OSError, BridgeClientError) as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_stop_instance(timeout_seconds: float = 8.0) -> str:
    """Gracefully save and stop the isolated test instance.

    Guarantees to terminate ONLY the explicitly verified test instance PID.
    Never terminates or interferes with any other process.
    """
    try:
        res = lifecycle.stop_test_instance(timeout_seconds=timeout_seconds)
        return json.dumps(res, indent=2)
    except (RuntimeError, OSError) as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_restore_keybinds() -> str:
    """Restore standard keybindings in the isolated test instance.

    Ensures WASD, Space, Shift, Ctrl, E (inventory), K (Example progress menu),
    and H (accessories) are properly mapped in options.txt.
    """
    try:
        updated = lifecycle.ensure_test_keybinds()
        return json.dumps({"status": "OK", "updated": updated}, indent=2)
    except OSError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_join_world(world_name: str = "Engineering_Autonomous_Test_World") -> str:
    """Join a singleplayer save in the running Minecraft instance."""
    try:
        client = _get_client()
        res = client.join_world(world_name=world_name)
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_leave_world() -> str:
    """Disconnect from current world and return to TitleScreen."""
    try:
        client = _get_client()
        res = client.leave_world()
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_get_state() -> str:
    """Read player spatial coords, health, food, active potion effects, motion, and world state.

    Also returns 'adapter_type' ('LIVE' or 'MOCK') to confirm physical execution.
    """
    try:
        client = _get_client()
        state = client.get_player_state()
        return json.dumps(state.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_get_inventory() -> str:
    """Read all 36 inventory slots, armor slots, offhand, and equipped accessories/trinkets."""
    try:
        client = _get_client()
        inv = client.get_player_inventory()
        return json.dumps(inv.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_give_item(
    item_id: str,
    count: int = 1,
    custom_name: str | None = None,
    lore: list[str] | None = None,
    custom_data: dict[str, str] | None = None,
) -> str:
    """Give item stack directly to player inventory with optional custom name, lore, and NBT custom_data tags.

    Mutating action: Only permitted in authorized test worlds.
    """
    try:
        client = _get_client()
        res = client.give_item(
            item_id=item_id,
            count=count,
            custom_name=custom_name,
            lore=lore,
            custom_data=custom_data,
            allow_mutations=True,
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_damage_player(
    amount: float = 1.0,
    damage_type: str = "generic",
) -> str:
    """Inflict authoritative damage on the player to test combat, armor, or emergency rescue mechanics.

    Mutating action: Only permitted in authorized test worlds.
    """
    try:
        client = _get_client()
        res = client.damage_player(
            amount=amount, damage_type=damage_type, allow_mutations=True
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_set_player_health(
    health: float = 20.0,
) -> str:
    """Set player health directly under IntegratedServer authority.

    Mutating action: Only permitted in authorized test worlds.
    """
    try:
        client = _get_client()
        res = client.set_player_health(health=health, allow_mutations=True)
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_select_hotbar(slot_index: int) -> str:
    """Select active player hotbar slot (0..8)."""
    try:
        client = _get_client()
        res = client.select_hotbar_slot(slot_index=slot_index, allow_mutations=True)
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_equip_item(source_slot: int, destination: str) -> str:
    """Equip item from inventory slot into MAIN_HAND, OFF_HAND, HEAD, CHEST, LEGS, or FEET."""
    try:
        client = _get_client()
        res = client.equip_item(
            source_slot=source_slot, destination=destination, allow_mutations=True
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_equip_accessory(
    source_slot: int,
    accessory_slot: str = "hat",
) -> str:
    """Equip item into external Accessories or Trinkets slot (e.g. hat, necklace, belt, charm)."""
    try:
        client = _get_client()
        res = client.equip_accessory(
            source_slot=source_slot,
            accessory_slot=accessory_slot,
            allow_mutations=True,
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_player_action(
    action: str = "USE",
    hand: str = "MAIN_HAND",
    duration_ms: int = 100,
) -> str:
    """Perform player action: USE (right click), ATTACK (left click), EAT, DROP, SWAP_HANDS, or DOUBLE_JUMP."""
    try:
        client = _get_client()
        res = client.perform_player_action(
            action=action, hand=hand, duration_ms=duration_ms, allow_mutations=True
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_player_input(
    forward: float = 0.0,
    sideways: float = 0.0,
    jump: bool = False,
    sneak: bool = False,
    sprint: bool = False,
    duration_ms: int = 200,
) -> str:
    """Simulate WASD movement, jumping, sprinting, or sneaking with automatic key release."""
    try:
        client = _get_client()
        res = client.apply_player_input(
            forward=forward,
            sideways=sideways,
            jump=jump,
            sneak=sneak,
            sprint=sprint,
            duration_ms=duration_ms,
            allow_mutations=True,
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_look_at(x: float, y: float, z: float) -> str:
    """Direct player gaze towards 3D world coordinate (calculates yaw and pitch automatically)."""
    try:
        client = _get_client()
        res = client.look_at(x=x, y=y, z=z, allow_mutations=True)
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_press_key(
    key_name: str | None = None,
    key_code: int = 0,
    duration_ms: int = 100,
) -> str:
    """Inject direct key press into client (e.g. key_name='K' for Example menu, key_name='ESC' to close)."""
    try:
        client = _get_client()
        res = client.press_key(
            key_code=key_code,
            key_name=key_name,
            duration_ms=duration_ms,
            allow_mutations=True,
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_execute_command(command: str) -> str:
    """Execute authorized in-game command (e.g. '/gamemode creative', '/time set day', '/effect give ...')."""
    try:
        client = _get_client()
        res = client.execute_command(command=command, allow_mutations=True)
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_capture_screenshot(prefix: str = "agent_shot") -> str:
    """Capture native framebuffer screenshot into PNG file and return metadata and path."""
    try:
        client = _get_client()
        shot = client.capture_screenshot(filename_prefix=prefix)
        return json.dumps(shot.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_get_gui_state() -> str:
    """Inspect active Minecraft GUI screen, title, slots, and interactive widgets/buttons."""
    try:
        client = _get_client()
        gui = client.get_gui_state()
        return json.dumps(gui.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_click_gui_button(
    index: int = -1,
    label: str | None = None,
) -> str:
    """Click an interactive button or widget on the currently open GUI screen by index or label."""
    try:
        client = _get_client()
        res = client.click_gui_button(
            widget_index=index, widget_label=label, allow_mutations=True
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_interact_gui_slot(
    slot_id: int,
    button: int = 0,
    action: str = "PICKUP",
) -> str:
    """Click slot in active GUI container (e.g. inventory or chest)."""
    try:
        client = _get_client()
        res = client.click_gui_slot(
            slot_id=slot_id, button=button, action_type=action, allow_mutations=True
        )
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_write_gui_text(text: str) -> str:
    """Write text into currently focused GUI text field (e.g. search boxes, item names)."""
    try:
        client = _get_client()
        res = client.write_gui_text(text=text, allow_mutations=True)
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_get_chat(
    limit: int = 50,
    query: str | None = None,
) -> str:
    """Read recent chat messages, system alerts, and mod feedback from the Chat HUD ring buffer."""
    try:
        client = _get_client()
        chat = client.get_chat(limit=limit, query=query)
        return json.dumps(chat.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_get_capabilities() -> str:
    """Query dynamic capability registry (discovers all available, verified, or pending bridge capabilities)."""
    try:
        client = _get_client()
        caps = client.get_capabilities()
        return json.dumps(caps.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_run_scenario(
    scenario: str = "prototype",
    world: str = "Engineering_Autonomous_Test_World",
) -> str:
    """Run automated E2E test scenario ('prototype', 'crown', 'medallion', 'magnet', 'cloud', 'rocket', or 'all')."""
    try:
        client = _get_client()
        engine = GameplayScenarioEngine(client)
        reports = []
        if scenario == "crown":
            reports = [engine.run_cherry_blossom_crown_scenario(target_world=world)]
        elif scenario == "medallion":
            reports = [engine.run_heart_medallion_scenario(target_world=world)]
        elif scenario == "magnet":
            reports = [engine.run_love_magnet_scenario(target_world=world)]
        elif scenario == "cloud":
            reports = [engine.run_cloud_bottle_scenario(target_world=world)]
        elif scenario == "rocket":
            reports = [engine.run_endless_rocket_scenario(target_world=world)]
        elif scenario == "all":
            reports = engine.run_all_example_scenarios(target_world=world)
        else:
            reports = [engine.run_minimal_prototype_scenario(target_world=world)]

        from dataclasses import asdict, is_dataclass
        serialized = [asdict(r) if is_dataclass(r) else (r.model_dump() if hasattr(r, "model_dump") else str(r)) for r in reports]
        return json.dumps(serialized, indent=2, default=str)
    except (RuntimeError, BridgeClientError, OSError) as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_emergency_stop() -> str:
    """Emergency Stop: immediately halt all player movement and release all keys."""
    try:
        client = _get_client()
        res = client.emergency_stop()
        return json.dumps(res.model_dump(), indent=2)
    except BridgeClientError as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_task_journal(
    action: str = "status",
    goal: str | None = None,
    steps: list[str] | None = None,
    step_id: str | None = None,
    status: str = "PASS",
    error: str | None = None,
) -> str:
    """Read or update the persistent task journal (actions: 'status', 'init', 'checkpoint').

    Enables agents to persist checkpoints across context loss or usage limits.
    """
    from bridge_companion.task_journal import TaskJournal

    journal = TaskJournal()
    try:
        if action == "status":
            return json.dumps(journal.get_resume_point(), indent=2)
        if action == "init":
            if not goal:
                return json.dumps(
                    {"status": "FAILED", "error": "goal is required for init"}, indent=2
                )
            data = journal.init_task(goal=goal, steps=steps or ["Default Step"])
            return json.dumps(data.model_dump(), indent=2)
        if action == "checkpoint":
            if not step_id:
                return json.dumps(
                    {"status": "FAILED", "error": "step_id is required for checkpoint"},
                    indent=2,
                )
            data = journal.record_step_result(
                step_id_or_name=step_id, status=status, error=error
            )
            return json.dumps(data.model_dump(), indent=2)
        return json.dumps(
            {"status": "FAILED", "error": f"Unknown action '{action}'"}, indent=2
        )
    except (RuntimeError, ValueError, OSError) as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


# --- Bridge 4.0 MCP Tools ---

@server.tool()
def minecraft_diagnostics_events(
    event_type: str | None = None,
    correlation_id: str | None = None,
    since_tick: int | None = None,
    limit: int = 100,
) -> str:
    """Query recorded lifecycle, block, entity, inventory, and mod events from ring buffer."""
    client = _get_client()
    try:
        res = client.query_events(
            event_type=event_type,
            correlation_id=correlation_id,
            since_tick=since_tick,
            limit=limit,
        )
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_diagnostics_packets(
    direction: str | None = None,
    packet_type: str | None = None,
    limit: int = 100,
) -> str:
    """Query packet traces with payload metadata and PII redaction."""
    client = _get_client()
    try:
        res = client.query_packets(
            direction=direction,
            packet_type=packet_type,
            limit=limit,
        )
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_diagnostics_ticks(samples: int = 60) -> str:
    """Query server and client tick telemetry, MSPT, instantaneous TPS, and active entity counts."""
    client = _get_client()
    try:
        res = client.get_tick_diagnostics(samples=samples)
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_trace_mod(
    action: str,
    trace_id: str,
    held_item: str | None = None,
    target_block: str | None = None,
) -> str:
    """Begin or end a correlated mod interaction trace session ('begin' or 'end')."""
    client = _get_client()
    try:
        if action == "begin":
            res = client.begin_mod_trace(
                trace_id=trace_id,
                action_name="MOD_INTERACTION",
                held_item=held_item,
                target_block=target_block,
            )
            return json.dumps(res.model_dump(), indent=2)
        elif action == "end":
            res = client.end_mod_trace(trace_id=trace_id)
            return json.dumps(res.model_dump(), indent=2)
        return json.dumps({"status": "FAILED", "error": f"Unknown trace action '{action}'"}, indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_inspect_item_components(
    slot: str | int = "MAIN_HAND",
    container_slot: int | None = None,
    x: int | None = None,
    y: int | None = None,
    z: int | None = None,
) -> str:
    """Deeply inspect 1.21.1 Data Components, custom data, lore, and enchantments of an item stack."""
    client = _get_client()
    try:
        res = client.inspect_item(
            target_slot=str(slot),
            container_slot=container_slot,
            container_x=x,
            container_y=y,
            container_z=z,
        )
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_diff_items(
    base_slot: str = "MAIN_HAND",
    target_slot: str = "OFF_HAND",
) -> str:
    """Diff two item stacks by data components, counts, and durability."""
    client = _get_client()
    try:
        res = client.diff_item_stacks(base_slot=base_slot, target_slot=target_slot)
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_query_registry(
    registry_id: str = "minecraft:item",
    search: str | None = None,
    limit: int = 50,
) -> str:
    """Query dynamic registries (items, blocks, entities, enchantments) with search filtering."""
    client = _get_client()
    try:
        res = client.query_registry(registry_id=registry_id, search_filter=search, limit=limit)
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_query_tag(
    registry_id: str = "minecraft:item",
    tag_id: str = "minecraft:axes",
) -> str:
    """Inspect all registered entries contained in a registry tag (e.g. #minecraft:mineable/axe)."""
    client = _get_client()
    try:
        res = client.query_tag(registry_id=registry_id, tag_id=tag_id)
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_test_fixture(
    action: str = "setup",
    fixture_id: str = "fixture_agent",
    health: float | None = None,
    hunger: int | None = None,
    clear_inv: bool = False,
) -> str:
    """Set up or tear down deterministic test fixtures in the game environment ('setup' or 'cleanup')."""
    from bridge_companion.testing_models import TestFixtureCleanupRequest, TestFixtureSetupRequest

    client = _get_client()
    try:
        if action == "setup":
            req = TestFixtureSetupRequest(
                fixture_id=fixture_id,
                player_health=health,
                player_hunger=hunger,
                clear_inventory=clear_inv if clear_inv else None,
            )
            res = client.setup_test_fixture(req)
            return json.dumps(res.model_dump(), indent=2)
        elif action == "cleanup":
            req_c = TestFixtureCleanupRequest(fixture_id=fixture_id)
            res_c = client.cleanup_test_fixture(req_c)
            return json.dumps(res_c.model_dump(), indent=2)
        return json.dumps({"status": "FAILED", "error": f"Unknown fixture action '{action}'"}, indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_evaluate_assertion(
    target: str,
    expected_value: str,
    assertion_type: str = "STATE",
    comparison_op: str = "EQUALS",
) -> str:
    """Evaluate deterministic assertions against player state, inventory, cooldowns, or temporal deltas."""
    from bridge_companion.testing_models import AssertionRequest

    client = _get_client()
    try:
        req = AssertionRequest(
            assertion_type=assertion_type,
            target=target,
            expected_value=expected_value,
            comparison_op=comparison_op,
        )
        res = client.evaluate_assertion(req)
        return json.dumps(res.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_temporal_snapshot(
    action: str = "capture",
    snapshot_id: str | None = None,
    since_tick: int | None = None,
) -> str:
    """Capture a temporal state snapshot or query timeline history ('capture' or 'history')."""
    client = _get_client()
    try:
        if action == "capture":
            res = client.capture_temporal_snapshot(snapshot_id=snapshot_id)
            return json.dumps(res.model_dump(), indent=2)
        elif action == "history":
            res_h = client.get_temporal_history(since_tick=since_tick)
            return json.dumps(res_h.model_dump(), indent=2)
        return json.dumps({"status": "FAILED", "error": f"Unknown temporal action '{action}'"}, indent=2)
    except Exception as e:
        return json.dumps({"status": "FAILED", "error": str(e)}, indent=2)


# ==============================================================================
# MCP Dynamic Discovery & Tool Search (Bridge 4.1)
# ==============================================================================

@server.tool()
def minecraft_discover_tools(category: str = "", query: str = "") -> str:
    """Discover available Minecraft Bridge MCP tools and capabilities by category or keyword.

    Categories: DIAGNOSTICS, TESTING, INSPECTION, GAMEPLAY, DOCTOR, BENCHMARK, MEMORY.
    Returns matched tool names, security levels, descriptions, and parameter hints.
    """
    tools_catalog = [
        {"name": "minecraft_status", "category": "LIFECYCLE", "security": "READ_ONLY", "description": "Get lifecycle, PID, safety verdict, and health"},
        {"name": "minecraft_start_instance", "category": "LIFECYCLE", "security": "ADMIN", "description": "Start isolated PrismLauncher test instance"},
        {"name": "minecraft_stop_instance", "category": "LIFECYCLE", "security": "ADMIN", "description": "Gracefully terminate verified test instance PID"},
        {"name": "minecraft_get_state", "category": "GAMEPLAY", "security": "READ_ONLY", "description": "Inspect player position, health, gamemode, dimension"},
        {"name": "minecraft_get_inventory", "category": "GAMEPLAY", "security": "READ_ONLY", "description": "Get hotbar, inventory slots, and armor"},
        {"name": "minecraft_give_item", "category": "GAMEPLAY", "security": "MUTATING_TEST", "description": "Spawn items into inventory in test world"},
        {"name": "minecraft_equip_item", "category": "GAMEPLAY", "security": "MUTATING_TEST", "description": "Equip hotbar slot to MAIN_HAND or OFF_HAND"},
        {"name": "minecraft_player_input", "category": "GAMEPLAY", "security": "MUTATING_TEST", "description": "Simulate movement WASD, jump, sprint, sneak"},
        {"name": "minecraft_look_at", "category": "GAMEPLAY", "security": "MUTATING_TEST", "description": "Turn player to look at target 3D world coordinate"},
        {"name": "minecraft_capture_screenshot", "category": "GAMEPLAY", "security": "READ_ONLY", "description": "Capture uncompressed screenshot for visual analysis"},
        {"name": "minecraft_get_gui_state", "category": "GAMEPLAY", "security": "READ_ONLY", "description": "Inspect currently open Screen, GUI widgets, buttons"},
        {"name": "minecraft_click_gui_button", "category": "GAMEPLAY", "security": "MUTATING_TEST", "description": "Click screen button by index or label"},
        {"name": "minecraft_get_chat", "category": "GAMEPLAY", "security": "READ_ONLY", "description": "Inspect HUD chat history with optional query filter"},
        {"name": "minecraft_get_capabilities", "category": "SYSTEM", "security": "READ_ONLY", "description": "Enumerate all bridge capabilities and security barriers"},
        {"name": "minecraft_run_scenario", "category": "TESTING", "security": "MUTATING_TEST", "description": "Execute deterministic 7-phase test scenario"},
        {"name": "minecraft_diagnostics_events", "category": "DIAGNOSTICS", "security": "READ_ONLY", "description": "Query recorded Fabric lifecycle, block, and mod events"},
        {"name": "minecraft_diagnostics_packets", "category": "DIAGNOSTICS", "security": "READ_ONLY", "description": "Query client/server network packet telemetry"},
        {"name": "minecraft_diagnostics_ticks", "category": "DIAGNOSTICS", "security": "READ_ONLY", "description": "Retrieve instantaneous TPS and MSPT tick history"},
        {"name": "minecraft_trace_mod", "category": "DIAGNOSTICS", "security": "MUTATING_TEST", "description": "Begin or end multi-mod causal interaction trace"},
        {"name": "minecraft_inspect_item_components", "category": "INSPECTION", "security": "READ_ONLY", "description": "Inspect 1.21.1 typed Data Components on items"},
        {"name": "minecraft_diff_items", "category": "INSPECTION", "security": "READ_ONLY", "description": "Compute structured component diff between two items"},
        {"name": "minecraft_query_registry", "category": "INSPECTION", "security": "READ_ONLY", "description": "Query registered items, blocks, fluids, and entities"},
        {"name": "minecraft_test_fixture", "category": "TESTING", "security": "MUTATING_TEST", "description": "Setup or clean test fixture in test world"},
        {"name": "minecraft_evaluate_assertion", "category": "TESTING", "security": "READ_ONLY", "description": "Evaluate assertion against live game state"},
        {"name": "minecraft_temporal_snapshot", "category": "TESTING", "security": "READ_ONLY", "description": "Capture snapshot or query temporal timeline history"},
        {"name": "minecraft_doctor_diagnose", "category": "DOCTOR", "security": "READ_ONLY", "description": "Execute full health check across toolchains, REST, and instance"},
        {"name": "minecraft_doctor_repair", "category": "DOCTOR", "security": "ADMIN", "description": "Auto-repair environment, tokens, keybinds, and options.txt"},
        {"name": "minecraft_analyze_root_cause", "category": "DIAGNOSTICS", "security": "READ_ONLY", "description": "Correlate logs, stacktraces, and events into CONFIRMED causes"},
        {"name": "minecraft_analyze_mod_conflicts", "category": "DIAGNOSTICS", "security": "READ_ONLY", "description": "Detect Mixin collisions, event races, and registry clashes"},
        {"name": "minecraft_record_scenario", "category": "TESTING", "security": "MUTATING_TEST", "description": "Capture scenario baseline, actions, and state changes for replay"},
        {"name": "minecraft_replay_scenario", "category": "TESTING", "security": "MUTATING_TEST", "description": "Replay recorded test scenario with repeatability scoring"},
        {"name": "minecraft_list_recordings", "category": "TESTING", "security": "READ_ONLY", "description": "Enumerate saved scenario recordings"},
        {"name": "minecraft_generate_tests", "category": "TESTING", "security": "READ_ONLY", "description": "Synthesize unit, integration, and E2E tests from Java source"},
        {"name": "minecraft_find_performance_regressions", "category": "BENCHMARK", "security": "READ_ONLY", "description": "Compare frametimes, MSPT, TPS, and GC pauses between builds"},
        {"name": "minecraft_query_technical_memory", "category": "MEMORY", "security": "READ_ONLY", "description": "Search persistent technical memory and empirical evidence"},
        {"name": "minecraft_store_evidence", "category": "MEMORY", "security": "ADMIN", "description": "Store verified test evidence linked to commit hash"},
    ]

    q = query.lower().strip()
    cat = category.upper().strip()

    filtered = []
    for t in tools_catalog:
        if cat and t["category"] != cat:
            continue
        if q and not (q in t["name"].lower() or q in t["description"].lower() or q in t["category"].lower()):
            continue
        filtered.append(t)

    return json.dumps({
        "matched_tools_count": len(filtered),
        "total_catalog_size": len(tools_catalog),
        "tools": filtered,
    }, indent=2)


# ==============================================================================
# Bridge 4.1 Advanced Engineering Tools
# ==============================================================================

@server.tool()
def minecraft_doctor_diagnose(check_live_network: bool = True) -> str:
    """Execute complete Bridge Doctor diagnostics across Java, Python, Gradle, and testbed."""
    from bridge_companion.bridge_doctor import BridgeDoctor
    from dataclasses import asdict
    try:
        doctor = BridgeDoctor()
        report = doctor.diagnose(check_live_network=check_live_network)
        return json.dumps(asdict(report), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "DOCTOR_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_doctor_repair(targets: list[str] | None = None, dry_run: bool = False) -> str:
    """Apply safe non-destructive automatic repairs to tokens, keybindings, and options.txt."""
    from bridge_companion.bridge_doctor import BridgeDoctor
    from dataclasses import asdict
    try:
        doctor = BridgeDoctor()
        report = doctor.repair(targets=targets, dry_run=dry_run)
        return json.dumps(asdict(report), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "REPAIR_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_analyze_root_cause(
    raw_stacktrace: str | None = None,
    logs: list[str] | None = None,
    git_diff_summary: str | None = None,
) -> str:
    """Correlate stacktraces, Minecraft logs, and git diffs to pinpoint root causes (CONFIRMED/PROBABLE)."""
    from bridge_companion.root_cause_analyzer import RootCauseAnalyzer
    from dataclasses import asdict
    try:
        analyzer = RootCauseAnalyzer()
        client = _get_client()
        recent_events = None
        tick_diag = None
        try:
            ev_res = client.query_events(limit=30)
            recent_events = [e.model_dump() for e in ev_res.events]
            t_res = client.get_tick_diagnostics(samples=30)
            tick_diag = t_res.model_dump()
        except Exception:
            pass

        report = analyzer.analyze(
            logs=logs,
            raw_stacktrace=raw_stacktrace,
            recent_events=recent_events,
            tick_diagnostics=tick_diag,
            git_diff_summary=git_diff_summary,
        )
        return json.dumps(asdict(report), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "ANALYSIS_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_analyze_mod_conflicts(registered_ids: list[str] | None = None) -> str:
    """Scan registered item/block IDs and mixin points for collisions and double processing hazards."""
    from bridge_companion.mod_conflict_analyzer import ModConflictAnalyzer
    from dataclasses import asdict
    try:
        analyzer = ModConflictAnalyzer()
        client = _get_client()
        ids = registered_ids or []
        if not ids:
            try:
                reg_items = client.query_registry("item")
                ids.extend(reg_items.identifiers)
            except Exception:
                pass

        report = analyzer.run_full_audit(registered_ids=ids)
        return json.dumps(asdict(report), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "CONFLICT_AUDIT_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_record_scenario(
    scenario_name: str,
    actions: list[dict[str, Any]],
    fixture: dict[str, Any] | None = None,
    assertions: list[dict[str, Any]] | None = None,
) -> str:
    """Record deterministic test scenario with initial/final snapshots and actions in quarantined test world."""
    from bridge_companion.record_replay import RecordReplayEngine, RecordedAction
    from bridge_companion.testing_models import TestFixtureSetupRequest, AssertionRequest
    from dataclasses import asdict
    try:
        client = _get_client()
        engine = RecordReplayEngine(client=client)

        fix_obj = TestFixtureSetupRequest(**fixture) if fixture else None
        rec_actions = [
            RecordedAction(
                step_index=i,
                offset_ms=a.get("offset_ms", i * 150),
                action_type=a.get("action_type", "INPUT"),
                parameters=a.get("parameters", {}),
            )
            for i, a in enumerate(actions)
        ]
        assert_objs = [AssertionRequest(**a) for a in assertions] if assertions else None

        recording = engine.record_scenario(
            name=scenario_name,
            fixture=fix_obj,
            actions=rec_actions,
            assertions=assert_objs,
        )
        return json.dumps(asdict(recording), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "RECORDING_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_replay_scenario(
    recording_id: str,
    tolerance_ms: int = 150,
    strict_state_check: bool = True,
) -> str:
    """Replay previously recorded test scenario and evaluate repeatability score."""
    from bridge_companion.record_replay import RecordReplayEngine
    from dataclasses import asdict
    try:
        client = _get_client()
        engine = RecordReplayEngine(client=client)
        report = engine.replay_scenario(
            recording_id=recording_id,
            tolerance_ms=tolerance_ms,
            strict_state_check=strict_state_check,
        )
        return json.dumps(asdict(report), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "REPLAY_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_list_recordings() -> str:
    """Enumerate all saved test scenario recordings with metadata."""
    from bridge_companion.record_replay import RecordReplayEngine
    try:
        client = _get_client()
        engine = RecordReplayEngine(client=client)
        recs = engine.list_recordings()
        return json.dumps({"recordings_count": len(recs), "recordings": recs}, indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "LIST_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_generate_tests(
    java_source_code: str,
    mod_id: str = "custom_mod",
    file_path: str | None = None,
) -> str:
    """Synthesize deterministic unit, integration, and E2E test scenarios from Fabric Java source code."""
    from bridge_companion.smart_test_generator import SmartTestGenerator
    from dataclasses import asdict
    try:
        generator = SmartTestGenerator()
        report = generator.generate_from_source(
            java_source_code=java_source_code,
            mod_id=mod_id,
            file_path=file_path,
        )
        return json.dumps(asdict(report), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "TEST_GEN_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_find_performance_regressions(
    baseline_profile: dict[str, Any],
    target_profile: dict[str, Any],
) -> str:
    """Compare frametimes, 1%-Low, MSPT, and GC pause metrics between builds to identify regressions."""
    from bridge_companion.regression_finder import PerformanceRegressionFinder, PerformanceProfile
    from dataclasses import asdict
    try:
        finder = PerformanceRegressionFinder()
        base = PerformanceProfile(**baseline_profile)
        tgt = PerformanceProfile(**target_profile)
        report = finder.compare_profiles(baseline=base, target=tgt)
        return json.dumps(asdict(report), indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "PERF_COMPARE_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_query_technical_memory(
    query: str | None = None,
    evidence_type: str | None = None,
    limit: int = 50,
) -> str:
    """Query persistent technical memory for empirical evidence records and historical test runs."""
    from bridge_companion.technical_memory import TechnicalMemoryEngine
    from dataclasses import asdict
    try:
        memory = TechnicalMemoryEngine()
        evs = memory.query_evidence(query=query, evidence_type=evidence_type, limit=limit)
        runs = memory.query_runs(limit=10)
        return json.dumps({
            "total_evidence_matched": len(evs),
            "evidence": [asdict(e) for e in evs],
            "recent_runs": [asdict(r) for r in runs],
        }, indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "MEMORY_QUERY_FAILED", "error": str(e)}, indent=2)


@server.tool()
def minecraft_store_evidence(
    claim: str,
    evidence_type: str,
    data: dict[str, Any],
    status: str = "CONFIRMED",
    commit_hash: str | None = None,
    trace_id: str | None = None,
) -> str:
    """Store empirical evidence record linking technical claims to verified diagnostics."""
    from bridge_companion.technical_memory import TechnicalMemoryEngine
    from dataclasses import asdict
    try:
        memory = TechnicalMemoryEngine()
        rec = memory.store_evidence(
            claim=claim,
            evidence_type=evidence_type,
            data=data,
            status=status,
            git_commit=commit_hash,
            trace_id=trace_id,
        )
        return json.dumps({"status": "OK", "evidence_record": asdict(rec)}, indent=2)
    except Exception as e:
        return json.dumps({"status": "ERROR", "error_code": "EVIDENCE_STORE_FAILED", "error": str(e)}, indent=2)


# ==============================================================================
# MCP Resources (Bridge 4.1)
# ==============================================================================

@server.resource("minecraft://status", name="bridge_status", description="Current bridge lifecycle, process PID, and adapter status")
def resource_bridge_status() -> str:
    status = lifecycle.get_lifecycle_status()
    return json.dumps(status, indent=2)


@server.resource("minecraft://capabilities", name="bridge_capabilities", description="Registry of all bridge capabilities and security barriers")
def resource_bridge_capabilities() -> str:
    client = _get_client()
    try:
        caps = client.get_capabilities()
        return json.dumps(caps.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "OFFLINE", "error": str(e)})


@server.resource("minecraft://memory", name="bridge_memory", description="Technical memory summary and recent test runs")
def resource_bridge_memory() -> str:
    from bridge_companion.technical_memory import TechnicalMemoryEngine
    engine = TechnicalMemoryEngine()
    return json.dumps(engine.get_summary(), indent=2)


@server.resource("minecraft://events", name="bridge_events", description="Recent diagnostic events from ring buffer")
def resource_bridge_events() -> str:
    client = _get_client()
    try:
        evs = client.query_events(limit=50)
        return json.dumps(evs.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "OFFLINE", "error": str(e)})


@server.resource("minecraft://metrics", name="bridge_metrics", description="Frametime and tick telemetry summary")
def resource_bridge_metrics() -> str:
    client = _get_client()
    try:
        ticks = client.get_tick_diagnostics(samples=60)
        return json.dumps(ticks.model_dump(), indent=2)
    except Exception as e:
        return json.dumps({"status": "OFFLINE", "error": str(e)})


@server.resource("minecraft://manifest", name="bridge_manifest", description="Machine-readable agent manifest")
def resource_bridge_manifest() -> str:
    import pathlib
    manifest_path = pathlib.Path(__file__).resolve().parents[3] / "bridge-agent-manifest.json"
    if manifest_path.exists():
        return manifest_path.read_text(encoding="utf-8")
    return json.dumps({"error": "bridge-agent-manifest.json not found"})


# ==============================================================================
# MCP Prompts (Bridge 4.1)
# ==============================================================================

@server.prompt(name="diagnose_mod_issue", description="Guide an AI agent through root-cause analysis of a Minecraft mod failure")
def prompt_diagnose_mod_issue(mod_id: str, error_description: str) -> list[dict[str, Any]]:
    return [
        {
            "role": "user",
            "content": f"You are diagnosing an issue with Minecraft mod '{mod_id}'.\n"
                       f"Reported issue: {error_description}\n\n"
                       "Follow the Bridge 4.1 Root Cause Protocol:\n"
                       "1. Query recent events via `minecraft_diagnostics_events` and logs via `minecraft_get_chat`.\n"
                       "2. Run `minecraft_analyze_root_cause` with the stacktrace or log excerpt.\n"
                       "3. Run `minecraft_analyze_mod_conflicts` to check for Mixin or Registry collisions.\n"
                       "4. Classify findings into CONFIRMED, PROBABLE, or HYPOTHETICAL before recommending fixes.\n"
                       "5. Never guess: verify assertions via `minecraft_evaluate_assertion`.",
        }
    ]


@server.prompt(name="generate_component_test", description="Guide an AI agent to generate 1.21.1 Data Component tests")
def prompt_generate_component_test(item_id: str, component_type: str) -> list[dict[str, Any]]:
    return [
        {
            "role": "user",
            "content": f"Generate a deterministic verification test for item '{item_id}' with Data Component '{component_type}'.\n"
                       "Follow the 7-phase harness protocol:\n"
                       "1. Preflight -> 2. Snapshot -> 3. Fixture -> 4. Action -> 5. Assertion -> 6. Evidence -> 7. Cleanup.\n"
                       "Use `minecraft_inspect_item_components` and `minecraft_diff_items` to evaluate component deltas.",
        }
    ]


@server.prompt(name="benchmark_regression_check", description="Guide an AI agent to compare performance metrics and detect regressions")
def prompt_benchmark_regression_check(baseline_commit: str, current_commit: str) -> list[dict[str, Any]]:
    return [
        {
            "role": "user",
            "content": f"Compare performance between baseline commit '{baseline_commit}' and current '{current_commit}'.\n"
                       "Evaluate:\n"
                       "- Mean FPS and 1%-Low FPS\n"
                       "- Mean MSPT and 95th-percentile MSPT\n"
                       "- JVM Heap allocations and GC pauses\n"
                       "Run `minecraft_find_performance_regressions` and store empirical evidence via `minecraft_store_evidence`.",
        }
    ]


@server.prompt(name="doctor_health_check", description="Guide an AI agent to inspect and auto-repair Bridge environment")
def prompt_doctor_health_check() -> list[dict[str, Any]]:
    return [
        {
            "role": "user",
            "content": "Perform a complete Bridge Doctor diagnostic on the active workspace.\n"
                       "1. Execute `minecraft_doctor_diagnose`.\n"
                       "2. Inspect any warnings or errors across toolchains, instances, and skills.\n"
                       "3. If repairs are available, invoke `minecraft_doctor_repair`.\n"
                       "4. Confirm that all 6 core agent skills and capabilities are active.",
        }
    ]


@server.prompt(name="verify_release_candidate", description="Guide an AI agent to verify a mod release across the 7-phase harness")
def prompt_verify_release_candidate(mod_version: str) -> list[dict[str, Any]]:
    return [
        {
            "role": "user",
            "content": f"Execute full release candidate verification for Bridge / Mod version '{mod_version}'.\n"
                       "Protocol:\n"
                       "1. Run Java unit tests via gradlew test.\n"
                       "2. Run Python test suite via pytest.\n"
                       "3. Verify all 76 capabilities in `minecraft://capabilities`.\n"
                       "4. Execute deterministic scenario replay via `minecraft_replay_scenario`.\n"
                       "5. Verify that productive worlds remain quarantined and unharmed.",
        }
    ]



def main() -> None:
    """Run the MCP server over stdio."""
    logging.basicConfig(level=logging.INFO, stream=sys.stderr)
    server.run(transport="stdio")


if __name__ == "__main__":
    main()
