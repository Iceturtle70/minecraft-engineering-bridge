"""Tests for Automated World Joining, Discovery, and Disconnection."""

from __future__ import annotations

import pathlib

import pytest

from bridge_companion.benchmark_engine import BenchmarkEngine
from bridge_companion.benchmark_models import BenchmarkConfig
from bridge_companion.client import BridgeClient, BridgeClientError
from bridge_companion.models import WorldsResponse


def test_get_worlds(bridge_java_server) -> None:
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    worlds_resp = client.get_worlds()

    assert isinstance(worlds_resp, WorldsResponse)
    assert worlds_resp.total >= 2
    assert any(w.name == "Benchmark_Test_World" for w in worlds_resp.worlds)
    assert worlds_resp.status.value == "VERIFIED"


def test_join_world_singleplayer(bridge_java_server) -> None:
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    # 1. Join world
    join_resp = client.join_world(
        world_name="Benchmark_Test_World", wait_for_ready=True
    )
    assert join_resp.success is True
    assert join_resp.action == "JOIN"
    assert join_resp.target == "Benchmark_Test_World"
    assert join_resp.in_world is True

    # 2. Status reflects in_game and world_name
    status = client.get_status()
    assert status.minecraft.in_game is True
    assert status.minecraft.world_name == "Benchmark_Test_World"


def test_leave_world(bridge_java_server) -> None:
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    try:
        # First ensure we are in a world
        client.join_world(world_name="Benchmark_Test_World", wait_for_ready=True)

        # Disconnect
        leave_resp = client.leave_world()
        assert leave_resp.success is True
        assert leave_resp.action == "LEAVE"
        assert leave_resp.in_world is False

        # Status reflects game is left
        status = client.get_status()
        assert status.minecraft.in_game is False
    finally:
        client.join_world(world_name="Benchmark_Test_World", wait_for_ready=True)


def test_join_world_validation_error(bridge_java_server) -> None:
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    with pytest.raises(BridgeClientError, match="400"):
        client.join_world(world_name=None, server_address=None)


def test_benchmark_engine_auto_join_and_leave(
    bridge_java_server, tmp_path: pathlib.Path
) -> None:
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = BenchmarkEngine(client=client, output_base_dir=tmp_path)

    try:
        # Ensure starting outside of world
        client.leave_world()
        assert client.get_status().minecraft.in_game is False

        config = BenchmarkConfig(
            test_id="test_auto_world_benchmark",
            description="Benchmark with automated world join and leave",
            world_name="Benchmark_Test_World",
            auto_join_world=True,
            leave_world_after=True,
            warmup_seconds=0.5,
            measurement_seconds=1.0,
            repetitions=1,
        )

        report = engine.run(config)
        assert report.quality_assessment in ("PASSED", "HIGH_VARIANCE")
        assert len(report.runs) == 1

        # World should have been automatically left after benchmark
        status_after = client.get_status()
        assert status_after.minecraft.in_game is False
    finally:
        client.join_world(world_name="Benchmark_Test_World", wait_for_ready=True)
