"""Unit and integration tests for Bridge 4.0 Diagnostics, Inspection, and Testing Harness."""

from __future__ import annotations

import asyncio
import json
from pathlib import Path

from bridge_companion.client import BridgeClient
from bridge_companion.technical_memory import TechnicalMemoryEngine
from bridge_companion.test_harness import DeterministicTestHarness
from bridge_companion.testing_models import (
    AssertionRequest,
    TestFixtureCleanupRequest,
    TestFixtureSetupRequest,
)


def test_client_diagnostics_events(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    res = client.query_events(limit=50)

    assert res.count >= 0
    assert isinstance(res.events, list)
    assert res.metadata.status == "VERIFIED"


def test_client_packet_tracing(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    
    # Query packets
    res = client.query_packets(limit=10)
    assert res.count >= 0
    assert isinstance(res.packets, list)

    # Toggle tracing
    cfg = client.set_packet_tracing(enabled=True)
    assert cfg.enabled is True


def test_client_tick_diagnostics(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    res = client.get_tick_diagnostics(samples=20)

    assert res.stats.mean_server_mspt >= 0.0
    assert res.stats.estimated_tps > 0.0
    assert len(res.history) > 0


def test_client_mod_tracing(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    
    begin_report = client.begin_mod_trace(
        trace_id="trace_companion_test",
        action_name="BLOCK_HARVEST",
        held_item="minecraft:diamond_axe",
        target_block="minecraft:oak_log",
    )
    assert begin_report.trace_id == "trace_companion_test"
    assert begin_report.action_name == "BLOCK_HARVEST"

    end_report = client.end_mod_trace(trace_id="trace_companion_test")
    assert end_report.trace_id == "trace_companion_test"
    assert end_report.verification_status == "VERIFIED"


def test_client_item_inspection_and_diff(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    
    item = client.inspect_item(target_slot="MAIN_HAND")
    assert item.item_id == "minecraft:netherite_axe"
    assert item.custom_name == "God Axe"
    assert len(item.components) > 0
    assert item.enchantments.get("minecraft:sharpness") == 5

    diff = client.diff_item_stacks(base_slot="MAIN_HAND", target_slot="OFF_HAND")
    assert diff.metadata.status == "VERIFIED"


def test_client_registry_and_tag_queries(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    reg = client.query_registry(registry_id="minecraft:item", limit=10)
    assert reg.registry_id == "minecraft:item"
    assert len(reg.entries) > 0

    tag = client.query_tag(registry_id="minecraft:item", tag_id="minecraft:axes")
    assert tag.tag_id == "minecraft:axes"
    assert "minecraft:diamond_axe" in tag.entries


def test_client_test_fixture_and_assertions(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    # Setup fixture
    setup_req = TestFixtureSetupRequest(
        fixture_id="fixture_pytest_1",
        player_health=19.5,
        player_hunger=18,
    )
    setup_res = client.setup_test_fixture(setup_req)
    assert setup_res.fixture_id == "fixture_pytest_1"
    assert setup_res.applied is True

    # Assertion
    assert_req = AssertionRequest(
        assertion_type="STATE",
        target="player.health",
        expected_value="19.5",
        comparison_op="EQUALS",
    )
    assert_res = client.evaluate_assertion(assert_req)
    assert assert_res.passed is True

    # Cleanup
    cleanup_req = TestFixtureCleanupRequest(fixture_id="fixture_pytest_1")
    cleanup_res = client.cleanup_test_fixture(cleanup_req)
    assert cleanup_res.applied is True


def test_client_temporal_snapshots_and_history(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    snap = client.capture_temporal_snapshot("snap_pytest_1")
    assert snap.snapshot_id == "snap_pytest_1"
    assert snap.player is not None
    assert len(snap.inventory) > 0

    history = client.get_temporal_history(limit=10)
    assert history.snapshots_count > 0
    assert len(history.snapshots) > 0


def test_deterministic_test_harness(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    harness = DeterministicTestHarness(client)

    fixture = TestFixtureSetupRequest(
        fixture_id="harness_fixture_test",
        player_health=20.0,
    )
    assertions = [
        AssertionRequest(target="player.health", expected_value="20.0"),
    ]

    scenario_res = harness.run_scenario(
        name="health_check_scenario",
        fixture=fixture,
        assertions=assertions,
    )
    assert scenario_res.passed is True
    assert scenario_res.preflight_passed is True
    assert scenario_res.fixture_applied is True
    assert scenario_res.cleanup_success is True


def test_technical_memory_engine(tmp_path: Path):
    mem_file = tmp_path / "test_memory.json"
    engine = TechnicalMemoryEngine(memory_path=mem_file)

    rec = engine.record_run(
        run_id="run_1",
        suite_name="diagnostics_suite",
        total=10,
        passed=10,
        failed=0,
        duration=2.5,
        git_commit="abcdef1",
        mean_mspt=15.2,
        tps=20.0,
        capabilities=["diagnostics.events.query", "inspect.item.components"],
    )
    assert rec.run_id == "run_1"
    assert mem_file.exists()

    # Check regression with normal mspt
    reg = engine.check_regression(current_mean_mspt=16.0)
    assert reg["regression_detected"] is False

    # Check regression with high mspt
    reg_high = engine.check_regression(current_mean_mspt=35.0, threshold_percent=20.0)
    assert reg_high["regression_detected"] is True
    assert reg_high["increase_percent"] > 100.0


def test_mcp_v4_tools(bridge_java_server, monkeypatch):
    from bridge_companion import mcp_server

    monkeypatch.setattr(
        mcp_server,
        "_get_client",
        lambda base_url="http://127.0.0.1:28888": BridgeClient(
            base_url=bridge_java_server["url"], token=bridge_java_server["token"]
        ),
    )

    ev_res = asyncio.run(mcp_server.server.call_tool("mc_diagnose", {"action": "events"}))
    assert not ev_res.is_error
    ev = json.loads(ev_res.content[0].text)
    assert "events" in ev

    ticks_res = asyncio.run(mcp_server.server.call_tool("mc_diagnose", {"action": "ticks"}))
    assert not ticks_res.is_error
    ticks = json.loads(ticks_res.content[0].text)
    assert "stats" in ticks

    inspect_res = asyncio.run(
        mcp_server.server.call_tool("mc_diagnose", {"action": "inspect_item", "params": {"slot": "MAIN_HAND"}})
    )
    assert not inspect_res.is_error
    item = json.loads(inspect_res.content[0].text)
    assert item["item_id"] == "minecraft:netherite_axe"

    assert_res_call = asyncio.run(
        mcp_server.server.call_tool(
            "mc_testing",
            {"action": "assert", "params": {"target": "player.health", "expected_value": "20.0"}},
        )
    )
    assert not assert_res_call.is_error
    assert_res = json.loads(assert_res_call.content[0].text)
    assert "passed" in assert_res
