"""Tests for Native Minecraft Bridge MCP Server."""

from __future__ import annotations

import asyncio
import json
from unittest.mock import patch

from bridge_companion.client import BridgeClient
from bridge_companion.mcp_server import server


def test_mcp_tool_registration():
    """Verify that all required MCP tools are registered with schemas."""
    tools = asyncio.run(server.list_tools())
    tool_names = {t.name for t in tools}

    expected_tools = {
        "minecraft_status",
        "minecraft_start_instance",
        "minecraft_stop_instance",
        "minecraft_restore_keybinds",
        "minecraft_join_world",
        "minecraft_leave_world",
        "minecraft_get_state",
        "minecraft_get_inventory",
        "minecraft_give_item",
        "minecraft_select_hotbar",
        "minecraft_equip_item",
        "minecraft_equip_accessory",
        "minecraft_player_action",
        "minecraft_player_input",
        "minecraft_look_at",
        "minecraft_press_key",
        "minecraft_execute_command",
        "minecraft_capture_screenshot",
        "minecraft_get_gui_state",
        "minecraft_click_gui_button",
        "minecraft_interact_gui_slot",
        "minecraft_write_gui_text",
        "minecraft_get_chat",
        "minecraft_get_capabilities",
        "minecraft_run_scenario",
        "minecraft_emergency_stop",
        "minecraft_task_journal",
    }
    assert expected_tools.issubset(tool_names)


def test_mcp_status_call():
    """Test calling minecraft_status tool."""
    res = asyncio.run(server.call_tool("minecraft_status", {}))
    assert not res.is_error
    data = json.loads(res.content[0].text)
    assert "productive_instance" in data
    assert "test_instance" in data
    assert data["productive_instance"]["safety_verdict"] == "SAFE"


def test_mcp_restore_keybinds_call():
    """Test calling minecraft_restore_keybinds tool."""
    res = asyncio.run(server.call_tool("minecraft_restore_keybinds", {}))
    assert not res.is_error
    data = json.loads(res.content[0].text)
    assert data["status"] == "OK"


def test_mcp_bridge_tools_with_mock_server(bridge_java_server):
    """Test MCP tools that query running bridge HTTP server."""
    test_client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    with patch("bridge_companion.mcp_server._get_client", return_value=test_client):
        # 1. State
        res_state = asyncio.run(server.call_tool("minecraft_get_state", {}))
        assert not res_state.is_error
        data_state = json.loads(res_state.content[0].text)
        assert data_state["adapter_type"] == "MOCK"

        # 2. Chat
        res_chat = asyncio.run(
            server.call_tool("minecraft_get_chat", {"limit": 10})
        )
        assert not res_chat.is_error
        data_chat = json.loads(res_chat.content[0].text)
        assert data_chat["count"] >= 1

        # 3. Press Key (K opens menu in mock)
        res_key = asyncio.run(
            server.call_tool(
                "minecraft_press_key", {"key_code": 75, "key_name": "K"}
            )
        )
        assert not res_key.is_error
        data_key = json.loads(res_key.content[0].text)
        assert data_key["status"] == "OK"

        # 4. GUI State
        res_gui = asyncio.run(server.call_tool("minecraft_get_gui_state", {}))
        assert not res_gui.is_error
        data_gui = json.loads(res_gui.content[0].text)
        assert data_gui["has_active_screen"] is True

        # 5. Emergency Stop
        res_stop = asyncio.run(server.call_tool("minecraft_emergency_stop", {}))
        assert not res_stop.is_error
        data_stop = json.loads(res_stop.content[0].text)
        assert data_stop["status"] == "OK"


def test_mcp_task_journal(tmp_path):
    """Test task journal tool via MCP."""
    from bridge_companion.task_journal import TaskJournal

    tmp_journal = tmp_path / "task_journal.json"
    with patch(
        "bridge_companion.task_journal.DEFAULT_JOURNAL_PATH", tmp_journal
    ):
        # Init
        res_init = asyncio.run(
            server.call_tool(
                "minecraft_task_journal",
                {
                    "action": "init",
                    "goal": "Test accessories via MCP",
                    "steps": ["Step 1", "Step 2"],
                },
            )
        )
        assert not res_init.is_error
        data_init = json.loads(res_init.content[0].text)
        assert data_init["goal"] == "Test accessories via MCP"

        # Checkpoint
        res_cp = asyncio.run(
            server.call_tool(
                "minecraft_task_journal",
                {
                    "action": "checkpoint",
                    "step_id": "step_01",
                    "status": "PASS",
                },
            )
        )
        assert not res_cp.is_error
        data_cp = json.loads(res_cp.content[0].text)
        assert data_cp["current_step_index"] == 1

        # Status
        res_stat = asyncio.run(
            server.call_tool("minecraft_task_journal", {"action": "status"})
        )
        assert not res_stat.is_error
        data_stat = json.loads(res_stat.content[0].text)
        assert data_stat["next_step"]["step_id"] == "step_02"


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
    """Verify dynamic discovery returns matched tools by category and keyword."""
    res = asyncio.run(server.call_tool("minecraft_discover_tools", {"category": "DIAGNOSTICS"}))
    assert not res.is_error
    data = json.loads(res.content[0].text)
    assert data["matched_tools_count"] >= 3
    tool_names = [t["name"] for t in data["tools"]]
    assert "minecraft_diagnostics_events" in tool_names
    assert "minecraft_analyze_root_cause" in tool_names


def test_mcp_doctor_tools():
    """Verify Bridge Doctor MCP tools execute properly."""
    res = asyncio.run(server.call_tool("minecraft_doctor_diagnose", {"check_live_network": False}))
    assert not res.is_error
    data = json.loads(res.content[0].text)
    assert "overall_status" in data
    assert data["total_checks"] >= 5


def test_mcp_advanced_analysis_and_generation():
    """Verify root-cause, test-generation, and memory MCP tools."""
    # 1. Root cause
    res_rc = asyncio.run(server.call_tool(
        "minecraft_analyze_root_cause",
        {"raw_stacktrace": "java.lang.NullPointerException: test crash\n\tat com.test.Mod.tick(Mod.java:10)"}
    ))
    assert not res_rc.is_error
    rc_data = json.loads(res_rc.content[0].text)
    assert rc_data["overall_confidence"] == "CONFIRMED"

    # 2. Test generation
    res_gen = asyncio.run(server.call_tool(
        "minecraft_generate_tests",
        {"java_source_code": "public static final Item TEST_SWORD = register(new Item());", "mod_id": "test_mod"}
    ))
    assert not res_gen.is_error
    gen_data = json.loads(res_gen.content[0].text)
    assert gen_data["total_generated"] >= 1

    # 3. Store & query evidence
    res_ev = asyncio.run(server.call_tool(
        "minecraft_store_evidence",
        {"claim": "Item test sword verified", "evidence_type": "TEST_ASSERTION", "data": {"result": "PASS"}}
    ))
    assert not res_ev.is_error
    ev_data = json.loads(res_ev.content[0].text)
    assert ev_data["status"] == "OK"

    res_q = asyncio.run(server.call_tool(
        "minecraft_query_technical_memory",
        {"query": "sword"}
    ))
    assert not res_q.is_error
    q_data = json.loads(res_q.content[0].text)
    assert q_data["total_evidence_matched"] >= 1
