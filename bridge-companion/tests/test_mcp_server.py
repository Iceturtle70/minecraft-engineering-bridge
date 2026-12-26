"""Tests for Native Minecraft Bridge Router & Legacy MCP Servers."""

from __future__ import annotations

import asyncio
import json
from unittest.mock import patch

from bridge_companion.client import BridgeClient
from bridge_companion.gameplay_models import GuiSlot, GuiState, GuiWidget, ItemStack
from bridge_companion.mcp_server import _compact_dumps, build_mcp_server, server


def test_mcp_tool_registration():
    """Verify default Router MCP mode registers exactly the 9 compact router tools within schema budget."""
    tools = asyncio.run(server.list_tools())
    tool_names = {t.name for t in tools}

    expected_tools = {
        "mc_lifecycle",
        "mc_player",
        "mc_world",
        "mc_gui",
        "mc_pipeline",
        "mc_diagnose",
        "mc_testing",
        "mc_studio",
        "mc_schema",
    }
    assert tool_names == expected_tools

    serialized_schemas = json.dumps([t.model_dump() for t in tools], separators=(",", ":"))
    schema_bytes = len(serialized_schemas.encode("utf-8"))
    assert schema_bytes < 6500, f"Router tool schemas too large: {schema_bytes} bytes"


def test_mcp_compact_dumps_90pct_reduction():
    """Verify compact MCP wire serialization cuts 63-slot GuiState JSON size by >90%."""
    slots = [
        GuiSlot(slot_id=i, x=(i % 9) * 18 + 8, y=(i // 9) * 18 + 18, item=ItemStack(item_id="minecraft:air", count=0))
        for i in range(60)
    ]
    slots.extend(
        [
            GuiSlot(slot_id=60, x=8, y=140, item=ItemStack(item_id="minecraft:diamond", count=4)),
            GuiSlot(slot_id=61, x=26, y=140, item=ItemStack(item_id="minecraft:iron_ingot", count=16)),
            GuiSlot(slot_id=62, x=44, y=140, item=ItemStack(item_id="minecraft:oak_planks", count=64)),
        ]
    )
    gui = GuiState(
        has_active_screen=True,
        screen_class="GenericContainerScreen",
        screen_type="minecraft:generic_9x3",
        screen_title="Large Storage",
        screen_width=854,
        screen_height=480,
        gui_left=339,
        gui_top=128,
        background_width=176,
        background_height=222,
        slot_count=63,
        slots=slots,
        widgets=[
            GuiWidget(
                index=0,
                type="ButtonWidget",
                text="Sort",
                x=490,
                y=140,
                width=20,
                height=20,
                active=True,
                visible=True,
                tooltip="Sort chest",
            )
        ],
    )
    verbose_bytes = len(gui.model_dump_json(indent=2).encode("utf-8"))
    compact_text = _compact_dumps(gui)
    compact_bytes = len(compact_text.encode("utf-8"))
    reduction = 1.0 - (compact_bytes / verbose_bytes)
    assert reduction > 0.90, f"Expected >90% reduction, got {reduction:.2%} ({compact_bytes} vs {verbose_bytes})"

    parsed = json.loads(compact_text)
    assert len(parsed["slots"]) == 3
    assert parsed["screen_type"] == "minecraft:generic_9x3"


def test_mcp_legacy_mode_opt_in(bridge_java_server):
    """Verify BRIDGE_MCP_MODE=legacy opt-in preserves fine-grained tools and supports _get_client patching."""
    legacy = build_mcp_server("legacy")
    legacy_tools = {t.name for t in asyncio.run(legacy.list_tools())}
    expected_legacy = {
        "minecraft_status",
        "minecraft_start_instance",
        "minecraft_stop_instance",
        "minecraft_get_state",
        "minecraft_interact_block",
        "minecraft_execute_commands_batch",
        "minecraft_gui_mouse",
        "minecraft_inspect_block",
        "minecraft_inspect_container",
        "minecraft_inspect_block_entity",
    }
    assert expected_legacy.issubset(legacy_tools)
    assert len(legacy_tools) >= 58

    test_client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    with patch("bridge_companion.mcp_server._get_client", return_value=test_client):
        res_state = asyncio.run(legacy.call_tool("minecraft_get_state", {}))
        assert not res_state.is_error
        assert json.loads(res_state.content[0].text)["adapter_type"] == "MOCK"


def test_mcp_status_call():
    """Test calling mc_lifecycle status tool."""
    res = asyncio.run(server.call_tool("mc_lifecycle", {"action": "status"}))
    assert not res.is_error
    data = json.loads(res.content[0].text)
    assert "productive_instance" in data
    assert "test_instance" in data
    assert data["productive_instance"]["safety_verdict"] in ("SAFE", "USER_ACTIVE")


def test_mcp_restore_keybinds_call():
    """Test calling mc_lifecycle restore_keybinds tool."""
    res = asyncio.run(server.call_tool("mc_lifecycle", {"action": "restore_keybinds"}))
    assert not res.is_error
    data = json.loads(res.content[0].text)
    assert data["status"] == "OK"


def test_mcp_bridge_tools_with_mock_server(bridge_java_server):
    """Test Router MCP tools against running Bridge HTTP Mock server."""
    test_client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    with patch("bridge_companion.mcp_server._get_client", return_value=test_client):
        # 1. Player State
        res_state = asyncio.run(server.call_tool("mc_player", {"action": "state"}))
        assert not res_state.is_error
        assert json.loads(res_state.content[0].text)["adapter_type"] == "MOCK"

        # 2. Chat
        res_chat = asyncio.run(server.call_tool("mc_player", {"action": "chat", "params": {"limit": 10}}))
        assert not res_chat.is_error
        assert json.loads(res_chat.content[0].text)["count"] >= 1

        # 3. Press Key (K opens menu in mock)
        res_key = asyncio.run(
            server.call_tool("mc_player", {"action": "press_key", "params": {"key_code": 75, "key_name": "K"}})
        )
        assert not res_key.is_error
        assert json.loads(res_key.content[0].text)["status"] == "OK"

        # 4. GUI State & Semantic gui_act
        res_open = asyncio.run(server.call_tool("mc_gui", {"action": "open"}))
        assert not res_open.is_error
        res_gui = asyncio.run(server.call_tool("mc_gui", {"action": "state"}))
        assert not res_gui.is_error
        assert json.loads(res_gui.content[0].text)["has_active_screen"] is True

        res_act = asyncio.run(
            server.call_tool("mc_gui", {"action": "act", "params": {"selector": "text~=Recipe Book"}})
        )
        assert not res_act.is_error
        assert json.loads(res_act.content[0].text)["handled"] is True

        # 5. Emergency Stop
        res_stop = asyncio.run(server.call_tool("mc_player", {"action": "emergency_stop"}))
        assert not res_stop.is_error
        assert json.loads(res_stop.content[0].text)["status"] == "OK"

        # 6. World Interact + Batch + Block/Container/BE Inspect + Pipeline
        res_ib = asyncio.run(
            server.call_tool(
                "mc_world",
                {"action": "interact", "params": {"x": 104, "y": 64, "z": -200, "sneak": True}},
            )
        )
        assert not res_ib.is_error
        assert json.loads(res_ib.content[0].text)["action_result"] == "SUCCESS"

        res_batch = asyncio.run(
            server.call_tool(
                "mc_player",
                {
                    "action": "commands_batch",
                    "params": {"commands": ["time set day", "setblock 1 64 1 minecraft:stone"]},
                },
            )
        )
        assert not res_batch.is_error
        assert json.loads(res_batch.content[0].text)["succeeded"] == 2

        res_blk = asyncio.run(
            server.call_tool("mc_world", {"action": "block", "params": {"x": 102, "y": 64, "z": -200}})
        )
        assert not res_blk.is_error
        assert json.loads(res_blk.content[0].text)["block_id"] == "minecraft:oak_stairs"

        res_cont = asyncio.run(
            server.call_tool(
                "mc_world",
                {"action": "container", "params": {"x": 109, "y": 64, "z": -200, "side": "up", "include_nbt": True}},
            )
        )
        assert not res_cont.is_error
        assert json.loads(res_cont.content[0].text)["storage_source"] == "FABRIC_TRANSFER_API"

        res_be = asyncio.run(
            server.call_tool("mc_world", {"action": "block_entity", "params": {"x": 107, "y": 64, "z": -200}})
        )
        assert not res_be.is_error
        assert json.loads(res_be.content[0].text)["nbt"]["Levels"] == 4

        asyncio.run(server.call_tool("mc_player", {"action": "set_health", "params": {"health": 20.0}}))
        res_pipe = asyncio.run(
            server.call_tool(
                "mc_pipeline",
                {
                    "steps": [
                        {"op": "command", "command": "time set day"},
                        {"op": "assert", "target": "player.health", "expected_value": "20.0"},
                    ]
                },
            )
        )
        assert not res_pipe.is_error
        pipe_data = json.loads(res_pipe.content[0].text)
        assert pipe_data["success"] is True
        assert pipe_data["succeeded"] == 2


def test_mcp_task_journal(tmp_path):
    """Test task journal workflow via mc_testing Router tool."""
    tmp_journal = tmp_path / "task_journal.json"
    with patch("bridge_companion.task_journal.DEFAULT_JOURNAL_PATH", tmp_journal):
        res_init = asyncio.run(
            server.call_tool(
                "mc_testing",
                {
                    "action": "task_journal",
                    "params": {
                        "journal_action": "init",
                        "goal": "Test accessories via MCP",
                        "steps": ["Step 1", "Step 2"],
                    },
                },
            )
        )
        assert not res_init.is_error
        assert json.loads(res_init.content[0].text)["goal"] == "Test accessories via MCP"

        res_cp = asyncio.run(
            server.call_tool(
                "mc_testing",
                {
                    "action": "task_journal",
                    "params": {
                        "journal_action": "checkpoint",
                        "step_id": "step_01",
                        "status": "PASS",
                    },
                },
            )
        )
        assert not res_cp.is_error
        assert json.loads(res_cp.content[0].text)["current_step_index"] == 1

        res_stat = asyncio.run(
            server.call_tool(
                "mc_testing",
                {"action": "task_journal", "params": {"journal_action": "status"}},
            )
        )
        assert not res_stat.is_error
        assert json.loads(res_stat.content[0].text)["next_step"]["step_id"] == "step_02"


def test_mcp_resources_and_prompts_registered():
    """Verify MCP Resources and Prompts are correctly exposed."""
    resources = asyncio.run(server.list_resources())
    uris = {r.uri for r in resources}
    assert "minecraft://status" in uris
    assert "minecraft://capabilities" in uris
    assert "minecraft://memory" in uris
    assert "minecraft://manifest" in uris

    prompts = asyncio.run(server.list_prompts())
    prompt_names = {p.name for p in prompts}
    assert "diagnose_mod_issue" in prompt_names
    assert "generate_component_test" in prompt_names
    assert "benchmark_regression_check" in prompt_names
    assert "doctor_health_check" in prompt_names
    assert "verify_release_candidate" in prompt_names


def test_mcp_dynamic_discovery():
    """Verify on-demand mc_schema discovery returns domains and action references."""
    res_all = asyncio.run(server.call_tool("mc_schema", {"domain": ""}))
    assert not res_all.is_error
    all_data = json.loads(res_all.content[0].text)
    assert {"lifecycle", "player", "world", "gui", "pipeline", "diagnose", "testing", "studio"}.issubset(
        set(all_data["domains"].keys())
    )

    res_diag = asyncio.run(server.call_tool("mc_schema", {"domain": "diagnose"}))
    assert not res_diag.is_error
    diag_data = json.loads(res_diag.content[0].text)
    assert "events" in diag_data["actions"]
    assert "root_cause" in diag_data["actions"]


def test_mcp_doctor_tools():
    """Verify Bridge Doctor diagnostics execute via mc_diagnose."""
    res = asyncio.run(
        server.call_tool("mc_diagnose", {"action": "doctor", "params": {"check_live_network": False}})
    )
    assert not res.is_error
    data = json.loads(res.content[0].text)
    assert "overall_status" in data
    assert data["total_checks"] >= 5


def test_mcp_advanced_analysis_and_generation():
    """Verify root-cause, test-generation, and memory workflows via Router MCP tools."""
    res_rc = asyncio.run(
        server.call_tool(
            "mc_diagnose",
            {
                "action": "root_cause",
                "params": {
                    "raw_stacktrace": "java.lang.NullPointerException: test crash\n\tat com.test.Mod.tick(Mod.java:10)"
                },
            },
        )
    )
    assert not res_rc.is_error
    rc_data = json.loads(res_rc.content[0].text)
    assert rc_data["overall_confidence"] == "CONFIRMED"

    res_gen = asyncio.run(
        server.call_tool(
            "mc_testing",
            {
                "action": "generate_tests",
                "params": {
                    "java_source_code": "public static final Item TEST_SWORD = register(new Item());",
                    "mod_id": "test_mod",
                },
            },
        )
    )
    assert not res_gen.is_error
    gen_data = json.loads(res_gen.content[0].text)
    assert gen_data["total_generated"] >= 1

    res_ev = asyncio.run(
        server.call_tool(
            "mc_diagnose",
            {
                "action": "store_evidence",
                "params": {
                    "claim": "Item test sword verified",
                    "evidence_type": "TEST_ASSERTION",
                    "data": {"result": "PASS"},
                },
            },
        )
    )
    assert not res_ev.is_error
    assert json.loads(res_ev.content[0].text)["status"] == "OK"

    res_q = asyncio.run(
        server.call_tool("mc_diagnose", {"action": "memory_query", "params": {"query": "sword"}})
    )
    assert not res_q.is_error
    assert json.loads(res_q.content[0].text)["total_evidence_matched"] >= 1
