"""Tests for Record & Replay Engine."""

from __future__ import annotations

import json
from unittest.mock import MagicMock
from bridge_companion.client import BridgeClient
from bridge_companion.record_replay import (
    RecordReplayEngine,
    RecordedAction,
    ReplayReport,
    ScenarioRecording,
)
from bridge_companion.perception_models import PerceptionMetadata, PlayerPerception, Position3D
from bridge_companion.testing_models import (
    AssertionRequest,
    AssertionResult,
    TemporalStateSnapshot,
    TestFixtureSetupRequest,
)


def test_record_and_replay_with_mock_client():
    """Verify recording and replay lifecycle with mock adapter."""
    mock_client = MagicMock(spec=BridgeClient)
    meta = PerceptionMetadata(timestamp=1731000000, tick=100, adapter_type="MOCK")
    mock_client.capture_temporal_snapshot.return_value = TemporalStateSnapshot(
        snapshot_id="snap_1",
        timestamp=1731000000,
        tick=100,
        metadata=meta,
    )
    mock_client.get_status.return_value = MagicMock(minecraft=MagicMock(world_name="Engineering_Autonomous_Test_World"))
    mock_client.evaluate_assertion.return_value = AssertionResult(
        assertion_type="STATE",
        target="player.health",
        passed=True,
        actual_value="20.0",
        expected_value="20.0",
        comparison_op="EQUALS",
        message="Assertion OK",
        evaluated_tick=100,
        metadata=meta,
    )
    mock_client.query_events.return_value = MagicMock(events=[])

    engine = RecordReplayEngine(client=mock_client)

    # 1. Record
    recording = engine.record_scenario(
        name="test_run",
        fixture=TestFixtureSetupRequest(fixture_id="fix_test", player_health=20.0),
        actions=[
            RecordedAction(step_index=0, offset_ms=0, action_type="INPUT", parameters={"forward": 1.0})
        ],
        assertions=[
            AssertionRequest(target="player.health", expected_value="20.0")
        ],
    )

    assert isinstance(recording, ScenarioRecording)
    assert recording.passed is True
    assert len(recording.actions) == 1

    # 2. Replay
    replay = engine.replay_scenario(recording_id=recording.recording_id)
    assert isinstance(replay, ReplayReport)
    assert replay.success is True
    assert replay.classification == "DETERMINISTIC"
    assert replay.repeatability_score == 1.0

    # 3. List
    recs = engine.list_recordings()
    assert len(recs) >= 1
