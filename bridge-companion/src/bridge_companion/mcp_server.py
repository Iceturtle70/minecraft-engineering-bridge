"""Token-minimal Domain-Router Model Context Protocol (MCP) Server for Bridge 5.1."""

from __future__ import annotations

import json
import logging
import os
import sys
from dataclasses import asdict, is_dataclass
from typing import Any

from mcp.server.mcpserver import MCPServer

from bridge_companion import lifecycle
from bridge_companion.client import BridgeClient, BridgeClientError
from bridge_companion.gameplay_engine import GameplayScenarioEngine

logger = logging.getLogger("MinecraftBridgeMCP")

DEFAULT_BASE_URL = "http://127.0.0.1:28888"
_client_cache: dict[str, BridgeClient] = {}

DOMAIN_SCHEMAS: dict[str, dict[str, Any]] = {
    "lifecycle": {
        "actions": {
            "status": "no args -> PID, safety, bridge health, warm_standby",
            "start": "world_name?, timeout_seconds?, warm_standby?, idle_timeout_seconds?",
            "stop": "timeout_seconds?",
            "join_world": "world_name",
            "leave_world": "no args",
            "restore_keybinds": "no args",
            "configure_jdwp": "enable_jdwp, jdwp_port?",
            "hotswap": "class_files {fqcn: path}, jdwp_port?",
            "warm_status": "no args",
            "deploy_mod": "no args (instance must be stopped)",
        }
    },
    "player": {
        "actions": {
            "state": "non_empty?=true, compact?=true, fields?, since_rev?",
            "inventory": "non_empty?=true, compact?=true, since_rev?",
            "give": "item_id, count?, custom_name?, lore?, custom_data?, components_snbt?",
            "equip": "source_slot, destination",
            "equip_accessory": "source_slot, accessory_slot?",
            "hotbar": "slot_index",
            "look": "yaw, pitch",
            "look_at": "x, y, z",
            "input": "forward?, sideways?, jump?, sneak?, sprint?, duration_ms?",
            "action": "player_action (USE|ATTACK|EAT|DROP|SWAP_HANDS|DOUBLE_JUMP), hand?, duration_ms?, sneak?",
            "command": "command",
            "commands_batch": "commands[], stop_on_error?, include_feedback?",
            "damage": "amount, damage_type?",
            "set_health": "health",
            "press_key": "key_name?, key_code?, duration_ms?",
            "chat": "limit?, query?",
            "target": "no args",
            "perception": "no args",
            "emergency_stop": "no args",
        }
    },
    "world": {
        "actions": {
            "block": "x, y, z",
            "container": "x, y, z, side?, include_nbt?, non_empty?=true, compact?=true",
            "block_entity": "x, y, z, side?",
            "interact": "x, y, z, face?, hand?, sneak?, inside_block?",
            "mine": "x, y, z, duration_ms?",
            "place": "x, y, z, face?",
            "scan_region": "min_x, min_y, min_z, max_x, max_y, max_z, include_air?, offset?, limit?",
            "search_blocks": "origin_x, origin_y, origin_z, radius?, block_id?, limit?",
            "watch_block": "x, y, z, mode? (REGISTER|UNREGISTER|CHECK)",
            "scan_entities": "origin_x?, origin_y?, origin_z?, radius?, category?, entity_type?, limit?",
            "inspect_entity": "uuid",
            "track_entity": "uuid",
            "spatial": "origin_x, origin_y, origin_z, radius?, check_walkable?",
            "raycast": "origin_x, origin_y, origin_z, dir_x, dir_y, dir_z, max_distance?",
            "navigation": "start_x, start_y, start_z, dest_x, dest_y, dest_z",
            "snapshot": "snapshot_id?, min_x, min_y, min_z, max_x, max_y, max_z",
            "diff": "base_snapshot_id, target_snapshot_id?",
            "checkpoint": "x1, y1, z1, x2, y2, z2, checkpoint_id?, include_player?",
            "rollback": "checkpoint_id",
            "list_checkpoints": "no args",
        }
    },
    "gui": {
        "actions": {
            "state": "non_empty?=true, compact?=true, fields?, since_rev?",
            "act": "selector (tooltip~=|text~=|widget:index=|slot:item=|slot:|xy:), button?, mode?, scroll_delta?, shift?, ctrl?, wait_ticks?",
            "mouse": "x, y, button?, mode? (CLICK|PRESS|RELEASE|SCROLL|MOVE), scroll_delta?, horizontal_delta?, shift?, ctrl?",
            "open": "no args",
            "close": "no args",
            "slot": "slot_id, button?, action_type?",
            "button": "widget_index?, widget_label?",
            "text": "text",
            "screenshot": "prefix?, crop? (full|gui), crop_margin?, annotate?, annotate_empty_slots?, grid?",
        }
    },
    "pipeline": {
        "ops": [
            "command", "commands_batch", "give_item", "select_hotbar", "equip_item",
            "look_at", "player_action", "interact_block", "place_block", "mine_block",
            "gui_open", "gui_close", "gui_mouse", "gui_act", "gui_text", "gui_slot",
            "inspect_block", "inspect_container", "inspect_block_entity", "get_gui",
            "get_state", "checkpoint_create", "checkpoint_rollback", "tick_control",
            "wait_for (ticks|screen_open|screen_closed|block_id|block_property|container_contains|inventory_contains|event)",
            "assert",
        ]
    },
    "diagnose": {
        "actions": {
            "events": "event_type?, correlation_id?, since_tick?, limit?",
            "packets": "direction?, packet_type?, limit?",
            "packets_config": "enabled",
            "ticks": "samples?",
            "mixins": "target? (HandledScreen|MinecraftClient|*|...), mod_id?",
            "errors": "since_id?, limit?",
            "trace_begin": "trace_id, held_item?, target_block?",
            "trace_end": "trace_id",
            "mods": "filter?",
            "frametimes": "limit?",
            "inspect_item": "slot?, container_slot?, x?, y?, z?",
            "diff_items": "base_slot?, target_slot?",
            "registry": "registry_id?, namespace_filter?, search?, offset?, limit?",
            "tag": "registry_id?, tag_id?",
            "doctor": "check_live_network?",
            "repair": "targets?, dry_run?",
            "root_cause": "raw_stacktrace?, logs?, git_diff_summary?",
            "mod_conflicts": "registered_ids?",
            "regression": "baseline_profile, target_profile",
            "memory_query": "query?, evidence_type?, limit?",
            "store_evidence": "claim, evidence_type, data, status?, commit_hash?, trace_id?",
        }
    },
    "testing": {
        "actions": {
            "fixture_setup": "fixture_id?, health?, hunger?, clear_inv?",
            "fixture_cleanup": "fixture_id?",
            "assert": "target, expected_value, assertion_type?, comparison_op?",
            "snapshot": "snapshot_id?",
            "history": "since_tick?, limit?",
            "tick_control": "mode (STATUS|FREEZE|UNFREEZE|STEP|SPRINT|RATE), ticks?, rate?, wait?",
            "run_scenario": "scenario?, world?",
            "record": "scenario_name, actions[], fixture?, assertions?",
            "replay": "recording_id, tolerance_ms?, strict_state_check?",
            "list_recordings": "no args",
            "generate_tests": "java_source_code, mod_id?, file_path?",
            "task_journal": "journal_action (status|init|checkpoint), goal?, steps?, step_id?, status?, error?",
        }
    },
    "studio": {
        "actions": {
            "shader_status": "no args -> iris_installed, pipeline_class, using_iris_pipeline, options, parsed_errors",
            "shader_reload": "project_dir? (syncs+reloads) | pack_name?, enabled?, options?, reset_options?",
            "shader_ab_test": "project_dir?, pack_name?, options?, camera_pos?, look_target?, time_of_day?, weather?, write_diff_image?",
            "image_diff": "before_path, after_path, write_diff_image?, diff_output_path?, pixel_threshold?",
            "packs_list": "no args -> resource_packs, data_packs, dirs",
            "resourcepack_reload": "project_dir? (validates+syncs+applies) | enable[]?, disable[]?, reload?",
            "datapack_reload": "project_dir? (validates+syncs+reloads) | enable[]?, disable[]?, world_name?",
            "scaffold": "kind (shader|resourcepack|datapack|mod), name, workspace_root?, mod_id?, author?",
            "mod_build": "project_dir, task? (remapJar|compileJava|build)",
            "mod_hotswap": "project_dir, jdwp_port?, mapping_mode? (remap|named)",
            "mod_deploy": "project_dir, jar_path?",
            "mod_cycle": "project_dir, prefer_hotswap?, jdwp_port?, world_name?, verify_mixin_target?, verify_registry_id?, pipeline_steps?",
            "mod_uninstall": "mod_key",
            "runclient_init": "project_dir, jdwp_port?",
            "studio_cleanup": "no args -> removes studio-managed dev shaders/packs/mods",
        }
    },
}


_TOOL_ERRORS = (BridgeClientError, KeyError, TypeError, ValueError, OSError, RuntimeError)


def _strip_noise(value: Any) -> Any:
    if is_dataclass(value) and not isinstance(value, type):
        value = asdict(value)
    elif hasattr(value, "model_dump"):
        value = value.model_dump()

    if isinstance(value, dict):
        out: dict[str, Any] = {}
        for k, v in value.items():
            if k in ("slots", "main_inventory") and isinstance(v, list):
                filtered_list = []
                for idx, entry in enumerate(v):
                    cleaned_entry = _strip_noise(entry)
                    if isinstance(cleaned_entry, dict):
                        item_obj = cleaned_entry.get("item") if "item" in cleaned_entry else cleaned_entry
                        item_id = item_obj.get("item_id") if isinstance(item_obj, dict) else None
                        cnt = item_obj.get("count", 0) if isinstance(item_obj, dict) else 0
                        if item_id == "minecraft:air" and cnt == 0:
                            continue
                        if k == "main_inventory" and "slot" not in cleaned_entry:
                            cleaned_entry["slot"] = idx
                    filtered_list.append(cleaned_entry)
                out[k] = filtered_list
                continue

            cleaned = _strip_noise(v)
            if cleaned is None:
                continue
            if k in ("glint", "unchanged", "cropped", "annotated") and cleaned is False:
                continue
            if cleaned == [] and k in ("lore", "live_errors", "feedback", "slot_deltas", "active_effects", "accessories", "top_frames"):
                continue
            if cleaned == {} and k in ("enchantments", "legend", "data", "saved"):
                continue
            out[k] = cleaned
        return out

    if isinstance(value, list):
        return [_strip_noise(item) for item in value]

    return value


def _compact_dumps(obj: Any, strip_air: bool = True) -> str:
    payload = _strip_noise(obj) if strip_air else (
        asdict(obj) if is_dataclass(obj) and not isinstance(obj, type) else (obj.model_dump() if hasattr(obj, "model_dump") else obj)
    )
    return json.dumps(payload, separators=(",", ":"), ensure_ascii=False, default=str)


def _get_client(base_url: str = DEFAULT_BASE_URL) -> BridgeClient:
    """Return a cached Keep-Alive BridgeClient, refreshing automatically if session token changed."""
    discovered_token = BridgeClient._auto_discover_token()
    cached = _client_cache.get(base_url)
    if cached is None or (discovered_token and cached.token != discovered_token):
        if cached is not None:
            cached.close()
        cached = BridgeClient(base_url=base_url, token=discovered_token)
        _client_cache[base_url] = cached
    return cached


def _register_router_tools(mcp: MCPServer) -> None:
    @mcp.tool()
    def mc_lifecycle(
        action: str = "status",
        world_name: str | None = None,
        timeout_seconds: float = 90.0,
        warm_standby: bool = False,
        idle_timeout_seconds: int = 600,
        enable_jdwp: bool = False,
        jdwp_port: int = 5005,
        class_files: dict[str, str] | None = None,
    ) -> str:
        """Manage isolated testbed instance, warm-standby & JDWP HotSwap (see mc_schema('lifecycle'))."""
        act = action.strip().lower()
        try:
            if act == "status":
                return _compact_dumps(lifecycle.get_lifecycle_status())
            if act == "start":
                return _compact_dumps(
                    lifecycle.start_test_instance(
                        timeout_seconds=timeout_seconds,
                        join_world=world_name if world_name is not None else lifecycle.TEST_WORLD_NAME,
                        warm_standby=warm_standby,
                        idle_timeout_seconds=idle_timeout_seconds,
                    )
                )
            if act == "stop":
                return _compact_dumps(lifecycle.stop_test_instance(timeout_seconds=min(timeout_seconds, 30.0)))
            if act == "join_world":
                lifecycle.touch_warm_activity()
                return _compact_dumps(_get_client().join_world(world_name=world_name or lifecycle.TEST_WORLD_NAME))
            if act == "leave_world":
                return _compact_dumps(_get_client().leave_world())
            if act == "restore_keybinds":
                return _compact_dumps({"status": "OK", "updated": lifecycle.ensure_test_keybinds()})
            if act == "warm_status":
                return _compact_dumps(lifecycle.get_warm_standby_status())
            if act == "configure_jdwp":
                return _compact_dumps(lifecycle.configure_test_jdwp(enable=enable_jdwp, port=jdwp_port))
            if act == "hotswap":
                from bridge_companion.hotswap import hotswap_classes

                if not class_files:
                    return _compact_dumps({"status": "FAILED", "error": "class_files {fqcn: path} required"})
                lifecycle.touch_warm_activity()
                return _compact_dumps(hotswap_classes(class_files, port=jdwp_port))
            if act == "deploy_mod":
                jar_path, sha = lifecycle.deploy_mod_to_test_instance()
                return _compact_dumps({"status": "OK", "jar": str(jar_path), "sha256": sha})
            return _compact_dumps({"status": "FAILED", "error": f"Unknown lifecycle action: {action}"})
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_player(action: str = "state", params: dict[str, Any] | None = None) -> str:
        """Player state, inventory, items, input & commands (see mc_schema('player'))."""
        p = params or {}
        act = action.strip().lower()
        lifecycle.touch_warm_activity()
        client = _get_client()
        try:
            if act == "state":
                return _compact_dumps(
                    client.get_player_state(
                        non_empty=bool(p.get("non_empty", True)),
                        compact=bool(p.get("compact", True)),
                        fields=p.get("fields"),
                        since_rev=p.get("since_rev"),
                    )
                )
            if act == "inventory":
                return _compact_dumps(
                    client.get_player_inventory(
                        non_empty=bool(p.get("non_empty", True)),
                        compact=bool(p.get("compact", True)),
                        since_rev=p.get("since_rev"),
                    )
                )
            if act == "give":
                return _compact_dumps(
                    client.give_item(
                        item_id=str(p["item_id"]),
                        count=int(p.get("count", 1)),
                        custom_name=p.get("custom_name"),
                        lore=p.get("lore"),
                        custom_data=p.get("custom_data"),
                        components_snbt=p.get("components_snbt"),
                    )
                )
            if act == "equip":
                return _compact_dumps(client.equip_item(int(p["source_slot"]), str(p.get("destination", "MAIN_HAND"))))
            if act == "equip_accessory":
                return _compact_dumps(client.equip_accessory(int(p["source_slot"]), str(p.get("accessory_slot", "hat"))))
            if act == "hotbar":
                return _compact_dumps(client.select_hotbar_slot(int(p.get("slot_index", p.get("slot", 0)))))
            if act == "look":
                return _compact_dumps(client.set_player_look(float(p["yaw"]), float(p["pitch"])))
            if act == "look_at":
                return _compact_dumps(client.look_at(float(p["x"]), float(p["y"]), float(p["z"])))
            if act == "input":
                return _compact_dumps(
                    client.apply_player_input(
                        forward=float(p.get("forward", 0.0)),
                        sideways=float(p.get("sideways", 0.0)),
                        jump=bool(p.get("jump", False)),
                        sneak=bool(p.get("sneak", False)),
                        sprint=bool(p.get("sprint", False)),
                        duration_ms=int(p.get("duration_ms", 200)),
                    )
                )
            if act == "action":
                return _compact_dumps(
                    client.perform_player_action(
                        action=str(p.get("player_action", p.get("type", "USE"))),
                        hand=str(p.get("hand", "MAIN_HAND")),
                        duration_ms=int(p.get("duration_ms", 100)),
                        sneak=bool(p.get("sneak", False)),
                    )
                )
            if act == "command":
                return _compact_dumps(client.execute_command(str(p["command"])))
            if act == "commands_batch":
                return _compact_dumps(
                    client.execute_commands_batch(
                        commands=list(p["commands"]),
                        stop_on_error=bool(p.get("stop_on_error", False)),
                        include_feedback=bool(p.get("include_feedback", True)),
                    )
                )
            if act == "damage":
                return _compact_dumps(client.damage_player(float(p.get("amount", 1.0)), str(p.get("damage_type", "generic"))))
            if act == "set_health":
                return _compact_dumps(client.set_player_health(float(p.get("health", 20.0))))
            if act == "press_key":
                return _compact_dumps(
                    client.press_key(
                        key_code=int(p.get("key_code", 0)),
                        key_name=p.get("key_name"),
                        duration_ms=int(p.get("duration_ms", 100)),
                    )
                )
            if act == "chat":
                return _compact_dumps(client.get_chat(limit=int(p.get("limit", 50)), query=p.get("query")))
            if act == "target":
                return _compact_dumps(client.get_target())
            if act == "perception":
                return _compact_dumps(client.get_player_perception())
            if act == "emergency_stop":
                return _compact_dumps(client.emergency_stop())
            return _compact_dumps({"status": "FAILED", "error": f"Unknown player action: {action}"})
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_world(action: str = "block", params: dict[str, Any] | None = None) -> str:
        """World blocks, containers, entities, checkpoints & rollback (see mc_schema('world'))."""
        p = params or {}
        act = action.strip().lower()
        lifecycle.touch_warm_activity()
        client = _get_client()
        try:
            if act == "block":
                return _compact_dumps(client.inspect_block(int(p["x"]), int(p["y"]), int(p["z"])))
            if act == "container":
                return _compact_dumps(
                    client.inspect_container(
                        int(p["x"]),
                        int(p["y"]),
                        int(p["z"]),
                        side=p.get("side"),
                        include_nbt=bool(p.get("include_nbt", False)),
                        non_empty=bool(p.get("non_empty", True)),
                        compact=bool(p.get("compact", True)),
                    )
                )
            if act == "block_entity":
                return _compact_dumps(client.inspect_block_entity(int(p["x"]), int(p["y"]), int(p["z"]), side=p.get("side")))
            if act == "interact":
                return _compact_dumps(
                    client.interact_block(
                        int(p["x"]),
                        int(p["y"]),
                        int(p["z"]),
                        face=str(p.get("face", "up")),
                        hand=str(p.get("hand", "MAIN_HAND")),
                        sneak=bool(p.get("sneak", False)),
                        inside_block=bool(p.get("inside_block", False)),
                    )
                )
            if act == "mine":
                return _compact_dumps(client.mine_block(int(p["x"]), int(p["y"]), int(p["z"]), duration_ms=int(p.get("duration_ms", 500))))
            if act == "place":
                return _compact_dumps(client.place_block(int(p["x"]), int(p["y"]), int(p["z"]), face=str(p.get("face", "up"))))
            if act == "scan_region":
                return _compact_dumps(
                    client.scan_region(
                        int(p["min_x"]), int(p["min_y"]), int(p["min_z"]),
                        int(p["max_x"]), int(p["max_y"]), int(p["max_z"]),
                        include_air=bool(p.get("include_air", False)),
                        offset=int(p.get("offset", 0)),
                        limit=int(p.get("limit", 1024)),
                    )
                )
            if act == "search_blocks":
                return _compact_dumps(
                    client.search_blocks(
                        int(p["origin_x"]), int(p["origin_y"]), int(p["origin_z"]),
                        radius=int(p.get("radius", 16)),
                        block_id=p.get("block_id"),
                        limit=int(p.get("limit", 64)),
                    )
                )
            if act == "watch_block":
                return _compact_dumps(client.watch_block(int(p["x"]), int(p["y"]), int(p["z"]), action=str(p.get("mode", "CHECK"))))
            if act == "scan_entities":
                return _compact_dumps(
                    client.scan_entities(
                        origin_x=p.get("origin_x"), origin_y=p.get("origin_y"), origin_z=p.get("origin_z"),
                        radius=float(p.get("radius", 32.0)), category=p.get("category"), entity_type=p.get("entity_type"),
                        limit=int(p.get("limit", 64)),
                    )
                )
            if act == "inspect_entity":
                return _compact_dumps(client.inspect_entity(str(p["uuid"])))
            if act == "track_entity":
                return _compact_dumps(client.track_entity(str(p["uuid"])))
            if act == "spatial":
                return _compact_dumps(
                    client.query_spatial(
                        int(p["origin_x"]), int(p["origin_y"]), int(p["origin_z"]),
                        radius=int(p.get("radius", 8)), check_walkable=bool(p.get("check_walkable", True)),
                    )
                )
            if act == "raycast":
                return _compact_dumps(
                    client.query_raycast(
                        float(p["origin_x"]),
                        float(p["origin_y"]),
                        float(p["origin_z"]),
                        float(p["dir_x"]),
                        float(p["dir_y"]),
                        float(p["dir_z"]),
                        max_distance=float(p.get("max_distance", 20.0)),
                    )
                )
            if act == "navigation":
                return _compact_dumps(
                    client.inspect_navigation(
                        int(p["dest_x"]),
                        int(p["dest_y"]),
                        int(p["dest_z"]),
                        start_x=int(p["start_x"]) if p.get("start_x") is not None else None,
                        start_y=int(p["start_y"]) if p.get("start_y") is not None else None,
                        start_z=int(p["start_z"]) if p.get("start_z") is not None else None,
                    )
                )
            if act == "snapshot":
                return _compact_dumps(
                    client.create_observation_snapshot(
                        int(p["min_x"]), int(p["min_y"]), int(p["min_z"]),
                        int(p["max_x"]), int(p["max_y"]), int(p["max_z"]),
                        custom_id=p.get("snapshot_id"),
                    )
                )
            if act == "diff":
                return _compact_dumps(client.diff_observation_snapshots(str(p["base_snapshot_id"]), p.get("target_snapshot_id")))
            if act == "checkpoint":
                return _compact_dumps(
                    client.create_checkpoint(
                        int(p["x1"]), int(p["y1"]), int(p["z1"]),
                        int(p["x2"]), int(p["y2"]), int(p["z2"]),
                        checkpoint_id=p.get("checkpoint_id"),
                        include_player=bool(p.get("include_player", True)),
                    )
                )
            if act == "rollback":
                return _compact_dumps(client.rollback_checkpoint(str(p["checkpoint_id"])))
            if act == "list_checkpoints":
                return _compact_dumps(client.list_checkpoints())
            return _compact_dumps({"status": "FAILED", "error": f"Unknown world action: {action}"})
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_gui(action: str = "state", params: dict[str, Any] | None = None) -> str:
        """Semantic GUI actions, mouse & Set-of-Mark screenshots (see mc_schema('gui'))."""
        p = params or {}
        act = action.strip().lower()
        lifecycle.touch_warm_activity()
        client = _get_client()
        try:
            if act == "state":
                return _compact_dumps(
                    client.get_gui_state(
                        non_empty=bool(p.get("non_empty", True)),
                        compact=bool(p.get("compact", True)),
                        fields=p.get("fields"),
                        since_rev=p.get("since_rev"),
                    )
                )
            if act == "act":
                return _compact_dumps(
                    client.gui_act(
                        selector=str(p["selector"]),
                        button=int(p.get("button", 0)),
                        action=str(p.get("mode", p.get("mouse_action", "CLICK"))),
                        scroll_delta=float(p.get("scroll_delta", 0.0)),
                        horizontal_delta=float(p.get("horizontal_delta", 0.0)),
                        shift=bool(p.get("shift", False)),
                        ctrl=bool(p.get("ctrl", False)),
                        wait_ticks=int(p.get("wait_ticks", 2)),
                    )
                )
            if act == "mouse":
                return _compact_dumps(
                    client.gui_mouse(
                        x=float(p["x"]),
                        y=float(p["y"]),
                        button=int(p.get("button", 0)),
                        action=str(p.get("mode", "CLICK")),
                        scroll_delta=float(p.get("scroll_delta", 0.0)),
                        horizontal_delta=float(p.get("horizontal_delta", 0.0)),
                        shift=bool(p.get("shift", False)),
                        ctrl=bool(p.get("ctrl", False)),
                    )
                )
            if act == "open":
                return _compact_dumps(client.open_gui())
            if act == "close":
                return _compact_dumps(client.close_gui())
            if act == "slot":
                return _compact_dumps(
                    client.click_gui_slot(int(p["slot_id"]), button=int(p.get("button", 0)), action_type=str(p.get("action_type", "PICKUP")))
                )
            if act == "button":
                return _compact_dumps(
                    client.click_gui_button(widget_index=int(p.get("widget_index", -1)), widget_label=p.get("widget_label"))
                )
            if act == "text":
                return _compact_dumps(client.write_gui_text(str(p["text"])))
            if act == "screenshot":
                return _compact_dumps(
                    client.capture_screenshot(
                        filename_prefix=str(p.get("prefix", "agent_shot")),
                        crop=str(p.get("crop", "full")),
                        crop_margin=int(p.get("crop_margin", 24)),
                        annotate=bool(p.get("annotate", False)),
                        annotate_empty_slots=bool(p.get("annotate_empty_slots", False)),
                        grid=bool(p.get("grid", False)),
                    )
                )
            return _compact_dumps({"status": "FAILED", "error": f"Unknown gui action: {action}"})
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_pipeline(
        steps: list[dict[str, Any]],
        stop_on_error: bool = True,
        checkpoint_box: dict[str, Any] | None = None,
        auto_rollback: bool = False,
        compact: bool = True,
    ) -> str:
        """Run multi-step pipeline with wait_for, assert & auto-rollback."""
        lifecycle.touch_warm_activity()
        try:
            res = _get_client().run_pipeline(
                steps=steps,
                stop_on_error=stop_on_error,
                checkpoint_box=checkpoint_box,
                auto_rollback=auto_rollback,
                compact=compact,
                allow_mutations=True,
            )
            return _compact_dumps(res)
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_diagnose(action: str = "events", params: dict[str, Any] | None = None) -> str:
        """Diagnostics, mixins, errors, ticks, inspection & memory (see mc_schema('diagnose'))."""
        p = params or {}
        act = action.strip().lower()
        client = _get_client()
        try:
            if act == "events":
                return _compact_dumps(
                    client.query_events(
                        event_type=p.get("event_type"),
                        correlation_id=p.get("correlation_id"),
                        since_tick=p.get("since_tick"),
                        limit=int(p.get("limit", 100)),
                    )
                )
            if act == "packets":
                return _compact_dumps(
                    client.query_packets(direction=p.get("direction"), packet_type=p.get("packet_type"), limit=int(p.get("limit", 100)))
                )
            if act == "packets_config":
                return _compact_dumps(client.set_packet_tracing(enabled=bool(p.get("enabled", True))))
            if act == "ticks":
                return _compact_dumps(client.get_tick_diagnostics(samples=int(p.get("samples", 60))))
            if act == "mixins":
                return _compact_dumps(client.inspect_mixins(target_class=str(p.get("target", "HandledScreen")), mod_id=p.get("mod_id")))
            if act == "errors":
                return _compact_dumps(client.get_live_errors(since_id=int(p.get("since_id", 0)), limit=int(p.get("limit", 50))))
            if act == "trace_begin":
                return _compact_dumps(
                    client.begin_mod_trace(
                        trace_id=str(p["trace_id"]),
                        action_name=str(p.get("action_name", "MOD_INTERACTION")),
                        held_item=p.get("held_item"),
                        target_block=p.get("target_block"),
                    )
                )
            if act == "trace_end":
                return _compact_dumps(client.end_mod_trace(trace_id=str(p["trace_id"])))
            if act == "mods":
                return _compact_dumps(client.get_mods(query=p.get("filter")))
            if act == "frametimes":
                return _compact_dumps(client.get_frametimes(limit=int(p.get("limit", 1000))))
            if act == "inspect_item":
                return _compact_dumps(
                    client.inspect_item(
                        target_slot=str(p.get("slot", "MAIN_HAND")),
                        container_slot=p.get("container_slot"),
                        container_x=p.get("x"),
                        container_y=p.get("y"),
                        container_z=p.get("z"),
                    )
                )
            if act == "diff_items":
                return _compact_dumps(client.diff_item_stacks(base_slot=str(p.get("base_slot", "MAIN_HAND")), target_slot=str(p.get("target_slot", "OFF_HAND"))))
            if act == "registry":
                return _compact_dumps(
                    client.query_registry(
                        registry_id=str(p.get("registry_id", "minecraft:item")),
                        namespace_filter=p.get("namespace_filter"),
                        search_filter=p.get("search"),
                        offset=int(p.get("offset", 0)),
                        limit=int(p.get("limit", 50)),
                    )
                )
            if act == "tag":
                return _compact_dumps(client.query_tag(registry_id=str(p.get("registry_id", "minecraft:item")), tag_id=str(p.get("tag_id", "minecraft:axes"))))
            if act == "doctor":
                from bridge_companion.bridge_doctor import BridgeDoctor

                return _compact_dumps(BridgeDoctor().diagnose(check_live_network=bool(p.get("check_live_network", True))))
            if act == "repair":
                from bridge_companion.bridge_doctor import BridgeDoctor

                return _compact_dumps(BridgeDoctor().repair(targets=p.get("targets"), dry_run=bool(p.get("dry_run", False))))
            if act == "root_cause":
                from bridge_companion.root_cause_analyzer import RootCauseAnalyzer

                recent_events = None
                tick_diag = None
                try:
                    recent_events = [e.model_dump() for e in client.query_events(limit=30).events]
                    tick_diag = client.get_tick_diagnostics(samples=30).model_dump()
                except _TOOL_ERRORS as exc:
                    logger.debug("Optional live root_cause enrichment skipped: %s", exc)
                return _compact_dumps(
                    RootCauseAnalyzer().analyze(
                        logs=p.get("logs"),
                        raw_stacktrace=p.get("raw_stacktrace"),
                        recent_events=recent_events,
                        tick_diagnostics=tick_diag,
                        git_diff_summary=p.get("git_diff_summary"),
                    )
                )
            if act == "mod_conflicts":
                from bridge_companion.mod_conflict_analyzer import ModConflictAnalyzer

                ids = list(p.get("registered_ids") or [])
                if not ids:
                    try:
                        ids.extend(e.id for e in client.query_registry("minecraft:item").entries)
                    except _TOOL_ERRORS as exc:
                        logger.debug("Optional mod_conflicts registry lookup skipped: %s", exc)
                return _compact_dumps(ModConflictAnalyzer().run_full_audit(registered_ids=ids))
            if act == "regression":
                from bridge_companion.regression_finder import (
                    PerformanceProfile,
                    PerformanceRegressionFinder,
                )

                return _compact_dumps(
                    PerformanceRegressionFinder().compare_profiles(
                        baseline=PerformanceProfile(**p["baseline_profile"]),
                        target=PerformanceProfile(**p["target_profile"]),
                    )
                )
            if act == "memory_query":
                from bridge_companion.technical_memory import TechnicalMemoryEngine

                mem = TechnicalMemoryEngine()
                evs = mem.query_evidence(query=p.get("query"), evidence_type=p.get("evidence_type"), limit=int(p.get("limit", 50)))
                return _compact_dumps({"total_evidence_matched": len(evs), "evidence": evs, "recent_runs": mem.query_runs(limit=10)})
            if act == "store_evidence":
                from bridge_companion.technical_memory import TechnicalMemoryEngine

                rec = TechnicalMemoryEngine().store_evidence(
                    claim=str(p["claim"]),
                    evidence_type=str(p["evidence_type"]),
                    data=dict(p.get("data") or {}),
                    status=str(p.get("status", "CONFIRMED")),
                    git_commit=p.get("commit_hash"),
                    trace_id=p.get("trace_id"),
                )
                return _compact_dumps({"status": "OK", "evidence_record": rec})
            return _compact_dumps({"status": "FAILED", "error": f"Unknown diagnose action: {action}"})
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_testing(action: str = "assert", params: dict[str, Any] | None = None) -> str:
        """Test harness, tick-control & record/replay (see mc_schema('testing'))."""
        p = params or {}
        act = action.strip().lower()
        lifecycle.touch_warm_activity()
        client = _get_client()
        try:
            if act == "fixture_setup":
                from bridge_companion.testing_models import TestFixtureSetupRequest

                return _compact_dumps(
                    client.setup_test_fixture(
                        TestFixtureSetupRequest(
                            fixture_id=str(p.get("fixture_id", "fixture_agent")),
                            player_health=p.get("health"),
                            player_hunger=p.get("hunger"),
                            clear_inventory=p.get("clear_inv") or None,
                        )
                    )
                )
            if act == "fixture_cleanup":
                from bridge_companion.testing_models import TestFixtureCleanupRequest

                return _compact_dumps(client.cleanup_test_fixture(TestFixtureCleanupRequest(fixture_id=str(p.get("fixture_id", "fixture_agent")))))
            if act == "assert":
                from bridge_companion.testing_models import AssertionRequest

                return _compact_dumps(
                    client.evaluate_assertion(
                        AssertionRequest(
                            assertion_type=str(p.get("assertion_type", "STATE")),
                            target=str(p["target"]),
                            expected_value=str(p["expected_value"]),
                            comparison_op=str(p.get("comparison_op", "EQUALS")),
                        )
                    )
                )
            if act == "snapshot":
                return _compact_dumps(client.capture_temporal_snapshot(snapshot_id=p.get("snapshot_id")))
            if act == "history":
                return _compact_dumps(client.get_temporal_history(since_tick=p.get("since_tick")))
            if act == "tick_control":
                return _compact_dumps(
                    client.control_ticks(
                        action=str(p.get("mode", p.get("tick_action", "STATUS"))),
                        ticks=int(p.get("ticks", 1)),
                        rate=float(p.get("rate", 20.0)),
                        wait=bool(p.get("wait", True)),
                    )
                )
            if act == "run_scenario":
                engine = GameplayScenarioEngine(client)
                sc = str(p.get("scenario", "prototype"))
                w = str(p.get("world", lifecycle.TEST_WORLD_NAME))
                mapping = {
                    "crown": engine.run_cherry_blossom_crown_scenario,
                    "medallion": engine.run_heart_medallion_scenario,
                    "magnet": engine.run_love_magnet_scenario,
                    "cloud": engine.run_cloud_bottle_scenario,
                    "rocket": engine.run_endless_rocket_scenario,
                    "all": engine.run_all_demo_scenarios,
                }
                res = mapping.get(sc, engine.run_minimal_prototype_scenario)(target_world=w)
                return _compact_dumps(res if isinstance(res, list) else [res])
            if act == "record":
                from bridge_companion.record_replay import (
                    RecordedAction,
                    RecordReplayEngine,
                )
                from bridge_companion.testing_models import (
                    AssertionRequest,
                    TestFixtureSetupRequest,
                )

                fix_obj = TestFixtureSetupRequest(**p["fixture"]) if p.get("fixture") else None
                actions = [
                    RecordedAction(
                        step_index=i,
                        offset_ms=a.get("offset_ms", i * 150),
                        action_type=a.get("action_type", "INPUT"),
                        parameters=a.get("parameters", {}),
                    )
                    for i, a in enumerate(p.get("actions") or [])
                ]
                asserts = [AssertionRequest(**a) for a in p["assertions"]] if p.get("assertions") else None
                return _compact_dumps(RecordReplayEngine(client=client).record_scenario(name=str(p["scenario_name"]), fixture=fix_obj, actions=actions, assertions=asserts))
            if act == "replay":
                from bridge_companion.record_replay import RecordReplayEngine

                return _compact_dumps(
                    RecordReplayEngine(client=client).replay_scenario(
                        recording_id=str(p["recording_id"]),
                        tolerance_ms=int(p.get("tolerance_ms", 150)),
                        strict_state_check=bool(p.get("strict_state_check", True)),
                    )
                )
            if act == "list_recordings":
                from bridge_companion.record_replay import RecordReplayEngine

                recs = RecordReplayEngine(client=client).list_recordings()
                return _compact_dumps({"recordings_count": len(recs), "recordings": recs})
            if act == "generate_tests":
                from bridge_companion.smart_test_generator import SmartTestGenerator

                return _compact_dumps(
                    SmartTestGenerator().generate_from_source(
                        java_source_code=str(p["java_source_code"]),
                        mod_id=str(p.get("mod_id", "custom_mod")),
                        file_path=p.get("file_path"),
                    )
                )
            if act == "task_journal":
                from bridge_companion.task_journal import TaskJournal

                j = TaskJournal()
                ja = str(p.get("journal_action", "status"))
                if ja == "status":
                    return _compact_dumps(j.get_resume_point())
                if ja == "init":
                    return _compact_dumps(j.init_task(goal=str(p["goal"]), steps=p.get("steps") or ["Step 1"]))
                if ja == "checkpoint":
                    return _compact_dumps(j.record_step_result(step_id_or_name=str(p["step_id"]), status=str(p.get("status", "PASS")), error=p.get("error")))
            return _compact_dumps({"status": "FAILED", "error": f"Unknown testing action: {action}"})
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_studio(action: str = "shader_status", params: dict[str, Any] | None = None) -> str:
        """Live shader, pack, image-diff & mod studio actions (see mc_schema('studio'))."""
        from bridge_companion import studio

        p = params or {}
        act = action.strip().lower()
        lifecycle.touch_warm_activity()
        try:
            if act == "shader_status":
                return _compact_dumps(_get_client().get_studio_shader_status())
            if act == "shader_reload":
                client = _get_client()
                if p.get("project_dir"):
                    return _compact_dumps(
                        studio.sync_and_reload_shader(
                            client,
                            project_dir=p["project_dir"],
                            pack_name=p.get("pack_name"),
                            options=p.get("options"),
                            reset_options=bool(p.get("reset_options", False)),
                        )
                    )
                return _compact_dumps(
                    client.reload_studio_shader(
                        pack_name=p.get("pack_name"),
                        enabled=p.get("enabled"),
                        options=p.get("options"),
                        reset_options=bool(p.get("reset_options", False)),
                    )
                )
            if act == "shader_ab_test":
                return _compact_dumps(
                    studio.run_shader_ab_test(
                        _get_client(),
                        project_dir=p.get("project_dir"),
                        pack_name=p.get("pack_name"),
                        options_after=p.get("options"),
                        camera_pos=tuple(float(v) for v in p["camera_pos"]) if p.get("camera_pos") else None,
                        look_target=tuple(float(v) for v in p["look_target"]) if p.get("look_target") else None,
                        time_of_day=str(p.get("time_of_day", "day")),
                        weather=str(p.get("weather", "clear")),
                        write_diff_image=bool(p.get("write_diff_image", True)),
                    )
                )
            if act == "image_diff":
                return _compact_dumps(
                    _get_client().diff_studio_images(
                        before_path=str(p["before_path"]),
                        after_path=str(p["after_path"]),
                        write_diff_image=bool(p.get("write_diff_image", True)),
                        diff_output_path=p.get("diff_output_path"),
                        pixel_threshold=int(p.get("pixel_threshold", 8)),
                    )
                )
            if act == "packs_list":
                return _compact_dumps(_get_client().list_studio_packs())
            if act == "resourcepack_reload":
                client = _get_client()
                if p.get("project_dir"):
                    return _compact_dumps(
                        studio.sync_and_reload_resourcepack(
                            client,
                            project_dir=p["project_dir"],
                            pack_name=p.get("pack_name"),
                            enable=bool(p.get("enable_pack", True)),
                        )
                    )
                return _compact_dumps(
                    client.apply_studio_resourcepacks(
                        enable=p.get("enable"),
                        disable=p.get("disable"),
                        reload=bool(p.get("reload", True)),
                    )
                )
            if act == "datapack_reload":
                client = _get_client()
                if p.get("project_dir"):
                    return _compact_dumps(
                        studio.sync_and_reload_datapack(
                            client,
                            project_dir=p["project_dir"],
                            pack_name=p.get("pack_name"),
                            world_name=str(p.get("world_name", lifecycle.TEST_WORLD_NAME)),
                        )
                    )
                return _compact_dumps(
                    client.reload_studio_datapacks(enable=p.get("enable"), disable=p.get("disable"))
                )
            if act == "scaffold":
                return _compact_dumps(
                    studio.scaffold_project(
                        kind=str(p["kind"]),
                        name=str(p["name"]),
                        workspace_root=p.get("workspace_root"),
                        mod_id=p.get("mod_id"),
                        author=str(p.get("author", "StudioAgent")),
                    )
                )
            if act == "mod_build":
                return _compact_dumps(
                    studio.build_mod_project(
                        project_dir=p["project_dir"],
                        task=str(p.get("task", "remapJar")),
                    )
                )
            if act == "mod_hotswap":
                return _compact_dumps(
                    studio.hotswap_mod_project(
                        project_dir=p["project_dir"],
                        jdwp_port=int(p.get("jdwp_port", 5005)),
                        mapping_mode=str(p.get("mapping_mode", "remap")),
                    )
                )
            if act == "mod_deploy":
                return _compact_dumps(
                    studio.deploy_dev_mod(project_dir=p["project_dir"], jar_path=p.get("jar_path"))
                )
            if act == "mod_cycle":
                return _compact_dumps(
                    studio.run_mod_dev_cycle(
                        project_dir=p["project_dir"],
                        prefer_hotswap=bool(p.get("prefer_hotswap", True)),
                        jdwp_port=int(p.get("jdwp_port", 5005)),
                        world_name=str(p.get("world_name", lifecycle.TEST_WORLD_NAME)),
                        verify_mixin_target=p.get("verify_mixin_target"),
                        verify_registry_id=p.get("verify_registry_id"),
                        pipeline_steps=p.get("pipeline_steps"),
                    )
                )
            if act == "mod_uninstall":
                return _compact_dumps(studio.uninstall_dev_mod(mod_key=str(p["mod_key"])))
            if act == "runclient_init":
                return _compact_dumps(
                    studio.prepare_runclient_dev_bridge(
                        project_dir=p["project_dir"],
                        jdwp_port=int(p.get("jdwp_port", 5005)),
                    )
                )
            if act == "studio_cleanup":
                return _compact_dumps(studio.studio_cleanup())
            return _compact_dumps({"status": "FAILED", "error": f"Unknown studio action: {action}"})
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "FAILED", "error": str(e)})

    @mcp.tool()
    def mc_schema(domain: str = "") -> str:
        """On-demand action and parameter reference for any domain (or all domains when empty)."""
        d = domain.strip().lower()
        if not d:
            summary = {
                dom: (list(spec["actions"].keys()) if "actions" in spec else spec["ops"])
                for dom, spec in DOMAIN_SCHEMAS.items()
            }
            return _compact_dumps({"domains": summary, "hint": "Pass domain name for exact params"})
        if d in DOMAIN_SCHEMAS:
            return _compact_dumps({"domain": d, **DOMAIN_SCHEMAS[d]})
        return _compact_dumps({"status": "FAILED", "error": f"Unknown domain '{domain}'", "valid": sorted(DOMAIN_SCHEMAS.keys())})


def _register_resources_and_prompts(mcp: MCPServer) -> None:
    @mcp.resource("minecraft://status", name="bridge_status", description="Current bridge lifecycle, process PID, and adapter status")
    def resource_bridge_status() -> str:
        return _compact_dumps(lifecycle.get_lifecycle_status())

    @mcp.resource("minecraft://capabilities", name="bridge_capabilities", description="Registry of all bridge capabilities and security barriers")
    def resource_bridge_capabilities() -> str:
        try:
            return _compact_dumps(_get_client().get_capabilities())
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "OFFLINE", "error": str(e)})

    @mcp.resource("minecraft://memory", name="bridge_memory", description="Technical memory summary and recent test runs")
    def resource_bridge_memory() -> str:
        from bridge_companion.technical_memory import TechnicalMemoryEngine

        return _compact_dumps(TechnicalMemoryEngine().get_summary())

    @mcp.resource("minecraft://events", name="bridge_events", description="Recent diagnostic events from ring buffer")
    def resource_bridge_events() -> str:
        try:
            return _compact_dumps(_get_client().query_events(limit=50))
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "OFFLINE", "error": str(e)})

    @mcp.resource("minecraft://metrics", name="bridge_metrics", description="Frametime and tick telemetry summary")
    def resource_bridge_metrics() -> str:
        try:
            return _compact_dumps(_get_client().get_tick_diagnostics(samples=60))
        except _TOOL_ERRORS as e:
            return _compact_dumps({"status": "OFFLINE", "error": str(e)})

    @mcp.resource("minecraft://manifest", name="bridge_manifest", description="Machine-readable agent manifest")
    def resource_bridge_manifest() -> str:
        import pathlib

        manifest_path = pathlib.Path(__file__).resolve().parents[3] / "bridge-agent-manifest.json"
        if manifest_path.exists():
            return _compact_dumps(json.loads(manifest_path.read_text(encoding="utf-8")), strip_air=False)
        return _compact_dumps({"error": "bridge-agent-manifest.json not found"})

    @mcp.prompt(name="diagnose_mod_issue", description="Guide an AI agent through root-cause analysis of a Minecraft mod failure")
    def prompt_diagnose_mod_issue(mod_id: str, error_description: str) -> list[dict[str, Any]]:
        return [
            {
                "role": "user",
                "content": (
                    f"You are diagnosing an issue with Minecraft mod '{mod_id}': {error_description}\n"
                    "Follow the Bridge 5.1 Root Cause Protocol:\n"
                    "1. Query live errors (`mc_diagnose(action='errors')`), mixins (`mc_diagnose(action='mixins', params={'target': 'HandledScreen'})`), and events (`mc_diagnose(action='events')`).\n"
                    "2. Run `mc_diagnose(action='root_cause')` with stacktrace/logs.\n"
                    "3. Classify findings as CONFIRMED, PROBABLE, or HYPOTHETICAL and verify via `mc_pipeline` / `mc_testing`."
                ),
            }
        ]

    @mcp.prompt(name="generate_component_test", description="Guide an AI agent to generate 1.21.1 Data Component tests")
    def prompt_generate_component_test(item_id: str, component_type: str) -> list[dict[str, Any]]:
        return [
            {
                "role": "user",
                "content": (
                    f"Generate a deterministic verification test for item '{item_id}' with Data Component '{component_type}'.\n"
                    "Prefer `mc_pipeline` with `checkpoint_box` + `auto_rollback: true` and verify components via `mc_diagnose(action='inspect_item')`."
                ),
            }
        ]

    @mcp.prompt(name="benchmark_regression_check", description="Guide an AI agent to compare performance metrics and detect regressions")
    def prompt_benchmark_regression_check(baseline_commit: str, current_commit: str) -> list[dict[str, Any]]:
        return [
            {
                "role": "user",
                "content": (
                    f"Compare performance between '{baseline_commit}' and '{current_commit}' (Mean FPS, 1%-Low, MSPT, GC pauses) "
                    "using `mc_diagnose(action='regression')` and store verified results via `mc_diagnose(action='store_evidence')`."
                ),
            }
        ]

    @mcp.prompt(name="doctor_health_check", description="Guide an AI agent to inspect and auto-repair Bridge environment")
    def prompt_doctor_health_check() -> list[dict[str, Any]]:
        return [
            {
                "role": "user",
                "content": (
                    "Execute `mc_diagnose(action='doctor')`. Inspect toolchains, instance quarantine, capabilities (94+), and skills; "
                    "run `mc_diagnose(action='repair')` if needed."
                ),
            }
        ]

    @mcp.prompt(name="verify_release_candidate", description="Guide an AI agent to verify a mod release across the 7-phase harness")
    def prompt_verify_release_candidate(mod_version: str) -> list[dict[str, Any]]:
        return [
            {
                "role": "user",
                "content": (
                    f"Verify release candidate '{mod_version}':\n"
                    "1. Run gradlew test & pytest.\n"
                    "2. Check `minecraft://capabilities` (94+ capabilities).\n"
                    "3. Run `mc_pipeline` with `auto_rollback: true` + `mc_testing(action='replay')`.\n"
                    "4. Confirm productive worlds remain untouched."
                ),
            }
        ]


def build_mcp_server(mode: str | None = None) -> MCPServer:
    """Create configured MCPServer in 'router' (9 compact tools, default) or 'legacy' (58 tools) mode."""
    selected = (mode or os.environ.get("BRIDGE_MCP_MODE", "router")).strip().lower()
    mcp = MCPServer(
        name="minecraft-bridge",
        instructions=(
            "Minecraft Engineering Bridge 5.1 (token-minimal router MCP + Live Creative Studio). "
            "Use mc_schema(domain) for exact parameters; prefer mc_pipeline, mc_studio, and mc_gui(action='act') with compact=true; "
            "isolated testbed '1.21.1-engineering-test' only."
        ),
        version="5.1.0",
    )
    if selected == "legacy":
        from bridge_companion.mcp_legacy import register_legacy_tools

        register_legacy_tools(mcp, lambda base_url=DEFAULT_BASE_URL: _get_client(base_url), _compact_dumps)
    else:
        _register_router_tools(mcp)
    _register_resources_and_prompts(mcp)
    return mcp


server = build_mcp_server()


def main() -> None:
    """Run the MCP server over stdio."""
    logging.basicConfig(level=logging.INFO, stream=sys.stderr)
    server.run(transport="stdio")


if __name__ == "__main__":
    main()
