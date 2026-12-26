"""Legacy 58-tool MCP surface preserved for explicit BRIDGE_MCP_MODE=legacy opt-in."""

from __future__ import annotations

import contextlib
from collections.abc import Callable
from dataclasses import asdict, is_dataclass
from typing import Any

from mcp.server.mcpserver import MCPServer

from bridge_companion import lifecycle
from bridge_companion.client import BridgeClient, BridgeClientError
from bridge_companion.gameplay_engine import GameplayScenarioEngine


def register_legacy_tools(
    server: MCPServer,
    get_client_fn: Callable[[str], BridgeClient],
    compact_dumps_fn: Callable[[Any], str],
) -> None:
    """Register all 58 fine-grained legacy tool names using Bridge 5.1 compact serialization."""

    def _err(exc: Exception, code: str | None = None) -> str:
        payload: dict[str, Any] = {"status": "FAILED", "error": str(exc)}
        if code:
            payload["error_code"] = code
        return compact_dumps_fn(payload)

    @server.tool()
    def minecraft_status() -> str:
        """Get lifecycle and bridge status."""
        return compact_dumps_fn(lifecycle.get_lifecycle_status())

    @server.tool()
    def minecraft_start_instance(
        timeout_seconds: float = 90.0,
        join_world: str = "Engineering_Autonomous_Test_World",
    ) -> str:
        """Start isolated test instance."""
        try:
            return compact_dumps_fn(lifecycle.start_test_instance(timeout_seconds=timeout_seconds, join_world=join_world))
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_stop_instance(timeout_seconds: float = 8.0) -> str:
        """Stop isolated test instance."""
        try:
            return compact_dumps_fn(lifecycle.stop_test_instance(timeout_seconds=timeout_seconds))
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_restore_keybinds() -> str:
        """Restore standard test keybindings."""
        try:
            return compact_dumps_fn({"status": "OK", "updated": lifecycle.ensure_test_keybinds()})
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_join_world(world_name: str = "Engineering_Autonomous_Test_World") -> str:
        """Join singleplayer world."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").join_world(world_name=world_name))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_leave_world() -> str:
        """Leave active world."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").leave_world())
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_get_state() -> str:
        """Read player state."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").get_player_state(non_empty=True, compact=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_get_inventory() -> str:
        """Read player inventory."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").get_player_inventory(non_empty=True, compact=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_give_item(
        item_id: str,
        count: int = 1,
        custom_name: str | None = None,
        lore: list[str] | None = None,
        custom_data: dict[str, str] | None = None,
        components_snbt: str | None = None,
    ) -> str:
        """Give test item."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").give_item(
                    item_id=item_id,
                    count=count,
                    custom_name=custom_name,
                    lore=lore,
                    custom_data=custom_data,
                    components_snbt=components_snbt,
                    allow_mutations=True,
                )
            )
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_damage_player(amount: float = 1.0, damage_type: str = "generic") -> str:
        """Damage player."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").damage_player(amount=amount, damage_type=damage_type, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_set_player_health(health: float = 20.0) -> str:
        """Set player health."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").set_player_health(health=health, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_select_hotbar(slot_index: int) -> str:
        """Select hotbar slot."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").select_hotbar_slot(slot_index=slot_index, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_equip_item(source_slot: int, destination: str) -> str:
        """Equip inventory slot."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").equip_item(source_slot=source_slot, destination=destination, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_equip_accessory(source_slot: int, accessory_slot: str = "hat") -> str:
        """Equip accessory slot."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").equip_accessory(source_slot=source_slot, accessory_slot=accessory_slot, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_player_action(
        action: str = "USE",
        hand: str = "MAIN_HAND",
        duration_ms: int = 100,
        sneak: bool = False,
    ) -> str:
        """Perform player action."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").perform_player_action(
                    action=action, hand=hand, duration_ms=duration_ms, sneak=sneak, allow_mutations=True
                )
            )
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_interact_block(
        x: int,
        y: int,
        z: int,
        face: str = "up",
        hand: str = "MAIN_HAND",
        sneak: bool = False,
        inside_block: bool = False,
    ) -> str:
        """Interact with block coordinates."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").interact_block(
                    x=x, y=y, z=z, face=face, hand=hand, sneak=sneak, inside_block=inside_block, allow_mutations=True
                )
            )
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_player_input(
        forward: float = 0.0,
        sideways: float = 0.0,
        jump: bool = False,
        sneak: bool = False,
        sprint: bool = False,
        duration_ms: int = 200,
    ) -> str:
        """Apply movement input."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").apply_player_input(
                    forward=forward, sideways=sideways, jump=jump, sneak=sneak, sprint=sprint, duration_ms=duration_ms, allow_mutations=True
                )
            )
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_look_at(x: float, y: float, z: float) -> str:
        """Look at block/entity coordinates."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").look_at(x=x, y=y, z=z, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_press_key(key_name: str | None = None, key_code: int = 0, duration_ms: int = 100) -> str:
        """Inject key press."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").press_key(key_code=key_code, key_name=key_name, duration_ms=duration_ms, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_execute_command(command: str) -> str:
        """Execute command."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").execute_command(command=command, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_execute_commands_batch(
        commands: list[str],
        stop_on_error: bool = False,
        include_feedback: bool = True,
    ) -> str:
        """Execute command batch."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").execute_commands_batch(
                    commands=commands, stop_on_error=stop_on_error, include_feedback=include_feedback, allow_mutations=True
                )
            )
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_capture_screenshot(prefix: str = "agent_shot") -> str:
        """Capture framebuffer screenshot."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").capture_screenshot(filename_prefix=prefix))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_get_gui_state() -> str:
        """Inspect active GUI screen."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").get_gui_state(non_empty=True, compact=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_click_gui_button(index: int = -1, label: str | None = None) -> str:
        """Click GUI widget."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").click_gui_button(widget_index=index, widget_label=label, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_interact_gui_slot(slot_id: int, button: int = 0, action: str = "PICKUP") -> str:
        """Click GUI slot."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").click_gui_slot(slot_id=slot_id, button=button, action_type=action, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_write_gui_text(text: str) -> str:
        """Type text in GUI field."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").write_gui_text(text=text, allow_mutations=True))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_gui_mouse(
        x: float,
        y: float,
        button: int = 0,
        action: str = "CLICK",
        scroll_delta: float = 0.0,
        horizontal_delta: float = 0.0,
        shift: bool = False,
        ctrl: bool = False,
    ) -> str:
        """Coordinate GUI mouse click/scroll."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").gui_mouse(
                    x=x, y=y, button=button, action=action, scroll_delta=scroll_delta,
                    horizontal_delta=horizontal_delta, shift=shift, ctrl=ctrl, allow_mutations=True
                )
            )
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_inspect_block(x: int, y: int, z: int) -> str:
        """Inspect block state."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").inspect_block(x=x, y=y, z=z))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_inspect_container(
        x: int,
        y: int,
        z: int,
        side: str | None = None,
        include_nbt: bool = False,
    ) -> str:
        """Inspect container storage."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").inspect_container(
                    x=x, y=y, z=z, side=side, include_nbt=include_nbt, non_empty=True, compact=True
                )
            )
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_inspect_block_entity(x: int, y: int, z: int, side: str | None = None) -> str:
        """Inspect block entity NBT/storage."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").inspect_block_entity(x=x, y=y, z=z, side=side))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_get_chat(limit: int = 50, query: str | None = None) -> str:
        """Read chat HUD."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").get_chat(limit=limit, query=query))
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_get_capabilities() -> str:
        """List bridge capabilities."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").get_capabilities())
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_run_scenario(scenario: str = "prototype", world: str = "Engineering_Autonomous_Test_World") -> str:
        """Run scenario."""
        try:
            client = get_client_fn("http://127.0.0.1:28888")
            engine = GameplayScenarioEngine(client)
            mapping = {
                "crown": engine.run_cherry_blossom_crown_scenario,
                "medallion": engine.run_heart_medallion_scenario,
                "magnet": engine.run_love_magnet_scenario,
                "cloud": engine.run_cloud_bottle_scenario,
                "rocket": engine.run_endless_rocket_scenario,
                "all": engine.run_all_demo_scenarios,
            }
            fn = mapping.get(scenario, engine.run_minimal_prototype_scenario)
            res = fn(target_world=world)
            reports = res if isinstance(res, list) else [res]
            serialized = [asdict(r) if is_dataclass(r) else (r.model_dump() if hasattr(r, "model_dump") else str(r)) for r in reports]
            return compact_dumps_fn(serialized)
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_emergency_stop() -> str:
        """Emergency stop."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").emergency_stop())
        except BridgeClientError as e:
            return _err(e)

    @server.tool()
    def minecraft_task_journal(
        action: str = "status",
        goal: str | None = None,
        steps: list[str] | None = None,
        step_id: str | None = None,
        status: str = "PASS",
        error: str | None = None,
    ) -> str:
        """Manage persistent task journal."""
        from bridge_companion.task_journal import TaskJournal

        journal = TaskJournal()
        try:
            if action == "status":
                return compact_dumps_fn(journal.get_resume_point())
            if action == "init":
                if not goal:
                    return compact_dumps_fn({"status": "FAILED", "error": "goal is required for init"})
                return compact_dumps_fn(journal.init_task(goal=goal, steps=steps or ["Default Step"]))
            if action == "checkpoint":
                if not step_id:
                    return compact_dumps_fn({"status": "FAILED", "error": "step_id is required for checkpoint"})
                return compact_dumps_fn(journal.record_step_result(step_id_or_name=step_id, status=status, error=error))
            return compact_dumps_fn({"status": "FAILED", "error": f"Unknown action '{action}'"})
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_diagnostics_events(
        event_type: str | None = None,
        correlation_id: str | None = None,
        since_tick: int | None = None,
        limit: int = 100,
    ) -> str:
        """Query events."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").query_events(
                    event_type=event_type, correlation_id=correlation_id, since_tick=since_tick, limit=limit
                )
            )
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_diagnostics_packets(
        direction: str | None = None,
        packet_type: str | None = None,
        limit: int = 100,
    ) -> str:
        """Query packets."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").query_packets(direction=direction, packet_type=packet_type, limit=limit))
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_diagnostics_ticks(samples: int = 60) -> str:
        """Query ticks telemetry."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").get_tick_diagnostics(samples=samples))
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_trace_mod(
        action: str,
        trace_id: str,
        held_item: str | None = None,
        target_block: str | None = None,
    ) -> str:
        """Begin or end mod trace."""
        client = get_client_fn("http://127.0.0.1:28888")
        try:
            if action == "begin":
                return compact_dumps_fn(client.begin_mod_trace(trace_id=trace_id, action_name="MOD_INTERACTION", held_item=held_item, target_block=target_block))
            if action == "end":
                return compact_dumps_fn(client.end_mod_trace(trace_id=trace_id))
            return compact_dumps_fn({"status": "FAILED", "error": f"Unknown trace action '{action}'"})
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_inspect_item_components(
        slot: str | int = "MAIN_HAND",
        container_slot: int | None = None,
        x: int | None = None,
        y: int | None = None,
        z: int | None = None,
    ) -> str:
        """Inspect item Data Components."""
        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").inspect_item(
                    target_slot=str(slot), container_slot=container_slot, container_x=x, container_y=y, container_z=z
                )
            )
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_diff_items(base_slot: str = "MAIN_HAND", target_slot: str = "OFF_HAND") -> str:
        """Diff two item stacks."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").diff_item_stacks(base_slot=base_slot, target_slot=target_slot))
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_query_registry(registry_id: str = "minecraft:item", search: str | None = None, limit: int = 50) -> str:
        """Query dynamic registry."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").query_registry(registry_id=registry_id, search_filter=search, limit=limit))
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_query_tag(registry_id: str = "minecraft:item", tag_id: str = "minecraft:axes") -> str:
        """Query registry tag."""
        try:
            return compact_dumps_fn(get_client_fn("http://127.0.0.1:28888").query_tag(registry_id=registry_id, tag_id=tag_id))
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_test_fixture(
        action: str = "setup",
        fixture_id: str = "fixture_agent",
        health: float | None = None,
        hunger: int | None = None,
        clear_inv: bool = False,
    ) -> str:
        """Setup or cleanup test fixture."""
        from bridge_companion.testing_models import TestFixtureCleanupRequest, TestFixtureSetupRequest

        client = get_client_fn("http://127.0.0.1:28888")
        try:
            if action == "setup":
                return compact_dumps_fn(
                    client.setup_test_fixture(
                        TestFixtureSetupRequest(
                            fixture_id=fixture_id,
                            player_health=health,
                            player_hunger=hunger,
                            clear_inventory=clear_inv if clear_inv else None,
                        )
                    )
                )
            if action == "cleanup":
                return compact_dumps_fn(client.cleanup_test_fixture(TestFixtureCleanupRequest(fixture_id=fixture_id)))
            return compact_dumps_fn({"status": "FAILED", "error": f"Unknown fixture action '{action}'"})
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_evaluate_assertion(
        target: str,
        expected_value: str,
        assertion_type: str = "STATE",
        comparison_op: str = "EQUALS",
    ) -> str:
        """Evaluate state assertion."""
        from bridge_companion.testing_models import AssertionRequest

        try:
            return compact_dumps_fn(
                get_client_fn("http://127.0.0.1:28888").evaluate_assertion(
                    AssertionRequest(
                        assertion_type=assertion_type,
                        target=target,
                        expected_value=expected_value,
                        comparison_op=comparison_op,
                    )
                )
            )
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_temporal_snapshot(action: str = "capture", snapshot_id: str | None = None, since_tick: int | None = None) -> str:
        """Capture or query temporal snapshots."""
        client = get_client_fn("http://127.0.0.1:28888")
        try:
            if action == "capture":
                return compact_dumps_fn(client.capture_temporal_snapshot(snapshot_id=snapshot_id))
            if action == "history":
                return compact_dumps_fn(client.get_temporal_history(since_tick=since_tick))
            return compact_dumps_fn({"status": "FAILED", "error": f"Unknown temporal action '{action}'"})
        except Exception as e:
            return _err(e)

    @server.tool()
    def minecraft_discover_tools(category: str = "", query: str = "") -> str:
        """Discover Bridge tools."""
        caps = get_client_fn("http://127.0.0.1:28888").get_capabilities() if not category and not query else None
        if caps is not None:
            return compact_dumps_fn(caps)
        return compact_dumps_fn({"category": category, "query": query, "hint": "Use BRIDGE_MCP_MODE=router + mc_schema for minimal tokens"})

    @server.tool()
    def minecraft_doctor_diagnose(check_live_network: bool = True) -> str:
        """Run Bridge Doctor diagnostics."""
        from bridge_companion.bridge_doctor import BridgeDoctor

        try:
            return compact_dumps_fn(BridgeDoctor().diagnose(check_live_network=check_live_network))
        except Exception as e:
            return _err(e, "DOCTOR_FAILED")

    @server.tool()
    def minecraft_doctor_repair(targets: list[str] | None = None, dry_run: bool = False) -> str:
        """Run Bridge Doctor repairs."""
        from bridge_companion.bridge_doctor import BridgeDoctor

        try:
            return compact_dumps_fn(BridgeDoctor().repair(targets=targets, dry_run=dry_run))
        except Exception as e:
            return _err(e, "REPAIR_FAILED")

    @server.tool()
    def minecraft_analyze_root_cause(
        raw_stacktrace: str | None = None,
        logs: list[str] | None = None,
        git_diff_summary: str | None = None,
    ) -> str:
        """Analyze root cause."""
        from bridge_companion.root_cause_analyzer import RootCauseAnalyzer

        try:
            analyzer = RootCauseAnalyzer()
            client = get_client_fn("http://127.0.0.1:28888")
            recent_events = None
            tick_diag = None
            try:
                recent_events = [e.model_dump() for e in client.query_events(limit=30).events]
                tick_diag = client.get_tick_diagnostics(samples=30).model_dump()
            except Exception:
                pass
            return compact_dumps_fn(
                analyzer.analyze(
                    logs=logs, raw_stacktrace=raw_stacktrace, recent_events=recent_events,
                    tick_diagnostics=tick_diag, git_diff_summary=git_diff_summary
                )
            )
        except Exception as e:
            return _err(e, "ANALYSIS_FAILED")

    @server.tool()
    def minecraft_analyze_mod_conflicts(registered_ids: list[str] | None = None) -> str:
        """Audit mod conflicts."""
        from bridge_companion.mod_conflict_analyzer import ModConflictAnalyzer

        try:
            ids = list(registered_ids or [])
            if not ids:
                with contextlib.suppress(Exception):
                    ids.extend(e.id for e in get_client_fn("http://127.0.0.1:28888").query_registry("minecraft:item").entries)
            return compact_dumps_fn(ModConflictAnalyzer().run_full_audit(registered_ids=ids))
        except Exception as e:
            return _err(e, "CONFLICT_AUDIT_FAILED")

    @server.tool()
    def minecraft_record_scenario(
        scenario_name: str,
        actions: list[dict[str, Any]],
        fixture: dict[str, Any] | None = None,
        assertions: list[dict[str, Any]] | None = None,
    ) -> str:
        """Record scenario."""
        from bridge_companion.record_replay import RecordedAction, RecordReplayEngine
        from bridge_companion.testing_models import AssertionRequest, TestFixtureSetupRequest

        try:
            client = get_client_fn("http://127.0.0.1:28888")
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
            return compact_dumps_fn(RecordReplayEngine(client=client).record_scenario(name=scenario_name, fixture=fix_obj, actions=rec_actions, assertions=assert_objs))
        except Exception as e:
            return _err(e, "RECORDING_FAILED")

    @server.tool()
    def minecraft_replay_scenario(recording_id: str, tolerance_ms: int = 150, strict_state_check: bool = True) -> str:
        """Replay recorded scenario."""
        from bridge_companion.record_replay import RecordReplayEngine

        try:
            client = get_client_fn("http://127.0.0.1:28888")
            return compact_dumps_fn(RecordReplayEngine(client=client).replay_scenario(recording_id=recording_id, tolerance_ms=tolerance_ms, strict_state_check=strict_state_check))
        except Exception as e:
            return _err(e, "REPLAY_FAILED")

    @server.tool()
    def minecraft_list_recordings() -> str:
        """List saved recordings."""
        from bridge_companion.record_replay import RecordReplayEngine

        try:
            recs = RecordReplayEngine(client=get_client_fn("http://127.0.0.1:28888")).list_recordings()
            return compact_dumps_fn({"recordings_count": len(recs), "recordings": recs})
        except Exception as e:
            return _err(e, "LIST_FAILED")

    @server.tool()
    def minecraft_generate_tests(java_source_code: str, mod_id: str = "custom_mod", file_path: str | None = None) -> str:
        """Synthesize tests from Java source."""
        from bridge_companion.smart_test_generator import SmartTestGenerator

        try:
            return compact_dumps_fn(SmartTestGenerator().generate_from_source(java_source_code=java_source_code, mod_id=mod_id, file_path=file_path))
        except Exception as e:
            return _err(e, "TEST_GEN_FAILED")

    @server.tool()
    def minecraft_find_performance_regressions(baseline_profile: dict[str, Any], target_profile: dict[str, Any]) -> str:
        """Compare performance profiles."""
        from bridge_companion.regression_finder import PerformanceProfile, PerformanceRegressionFinder

        try:
            return compact_dumps_fn(PerformanceRegressionFinder().compare_profiles(baseline=PerformanceProfile(**baseline_profile), target=PerformanceProfile(**target_profile)))
        except Exception as e:
            return _err(e, "PERF_COMPARE_FAILED")

    @server.tool()
    def minecraft_query_technical_memory(query: str | None = None, evidence_type: str | None = None, limit: int = 50) -> str:
        """Query technical memory."""
        from bridge_companion.technical_memory import TechnicalMemoryEngine

        try:
            mem = TechnicalMemoryEngine()
            evs = mem.query_evidence(query=query, evidence_type=evidence_type, limit=limit)
            runs = mem.query_runs(limit=10)
            return compact_dumps_fn({"total_evidence_matched": len(evs), "evidence": evs, "recent_runs": runs})
        except Exception as e:
            return _err(e, "MEMORY_QUERY_FAILED")

    @server.tool()
    def minecraft_store_evidence(
        claim: str,
        evidence_type: str,
        data: dict[str, Any],
        status: str = "CONFIRMED",
        commit_hash: str | None = None,
        trace_id: str | None = None,
    ) -> str:
        """Store evidence record."""
        from bridge_companion.technical_memory import TechnicalMemoryEngine

        try:
            rec = TechnicalMemoryEngine().store_evidence(
                claim=claim, evidence_type=evidence_type, data=data, status=status, git_commit=commit_hash, trace_id=trace_id
            )
            return compact_dumps_fn({"status": "OK", "evidence_record": rec})
        except Exception as e:
            return _err(e, "EVIDENCE_STORE_FAILED")
