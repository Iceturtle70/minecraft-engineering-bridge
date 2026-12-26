"""Record & Replay Engine for Minecraft Engineering Bridge 5.1.

Enables reproducible capture and safe playback of automated test scenarios
in authorized testbeds with non-determinism detection and repeatability scoring.
"""

from __future__ import annotations

import json
import logging
import pathlib
import time
from dataclasses import asdict, dataclass, field
from datetime import UTC, datetime
from typing import Any

from bridge_companion.client import BridgeClient
from bridge_companion.testing_models import (
    AssertionRequest,
    AssertionResult,
    TestFixtureSetupRequest,
)

logger = logging.getLogger("RecordReplayEngine")


@dataclass
class RecordedAction:
    step_index: int
    offset_ms: int
    action_type: str  # INPUT, LOOK_AT, CLICK_GUI, MINE_BLOCK, PLACE_BLOCK, COMMAND, EQUIP
    parameters: dict[str, Any] = field(default_factory=dict)


@dataclass
class ScenarioRecording:
    recording_id: str
    scenario_name: str
    timestamp: str
    minecraft_version: str
    world_name: str
    fixture: dict[str, Any] | None = None
    actions: list[RecordedAction] = field(default_factory=list)
    recorded_events: list[dict[str, Any]] = field(default_factory=list)
    initial_snapshot: dict[str, Any] | None = None
    final_snapshot: dict[str, Any] | None = None
    assertions: list[dict[str, Any]] = field(default_factory=list)
    passed: bool = True
    duration_ms: float = 0.0


@dataclass
class ReplayReport:
    recording_id: str
    scenario_name: str
    timestamp: str
    success: bool
    repeatability_score: float  # 0.0 to 1.0
    classification: str  # DETERMINISTIC, STOCHASTIC, FAILED_DIVERGENCE
    duration_ms: float
    state_divergences: list[str] = field(default_factory=list)
    assertion_results: list[AssertionResult] = field(default_factory=list)


class RecordReplayEngine:
    """Orchestrates test recording and deterministic replay in quarantined test environments."""

    def __init__(self, client: BridgeClient, storage_dir: pathlib.Path | None = None):
        self.client = client
        self.storage_dir = storage_dir or pathlib.Path("./recordings")
        self.storage_dir.mkdir(parents=True, exist_ok=True)

    def record_scenario(
        self,
        name: str,
        fixture: TestFixtureSetupRequest | None,
        actions: list[RecordedAction],
        assertions: list[AssertionRequest] | None = None,
        timeout_seconds: float = 15.0,
    ) -> ScenarioRecording:
        """Executes actions while capturing telemetry and snapshots into a ScenarioRecording."""
        start_time = time.perf_counter()
        recording_id = f"rec_{name}_{int(time.time())}"

        # 1. Pre-state snapshot
        initial_snap = None
        try:
            snap = self.client.capture_temporal_snapshot(f"{name}_rec_pre")
            initial_snap = snap.model_dump()
        except Exception as e:
            logger.warning("Could not capture initial snapshot: %s", e)

        # 2. Setup Fixture
        if fixture:
            try:
                self.client.setup_test_fixture(fixture)
            except Exception as e:
                logger.error("Fixture setup failed during recording: %s", e)

        # 3. Execute actions and capture timing
        start_action_time = time.perf_counter()
        executed_actions: list[RecordedAction] = []
        for action in actions:
            # Check relative delay
            current_offset = int((time.perf_counter() - start_action_time) * 1000)
            if action.offset_ms > current_offset:
                time.sleep((action.offset_ms - current_offset) / 1000.0)

            self._dispatch_action(action)
            executed_actions.append(action)

        # 4. Final snapshot
        final_snap = None
        try:
            snap = self.client.capture_temporal_snapshot(f"{name}_rec_post")
            final_snap = snap.model_dump()
        except Exception as e:
            logger.warning("Could not capture final snapshot: %s", e)

        # 5. Evaluate assertions
        assertion_results: list[dict[str, Any]] = []
        all_passed = True
        if assertions:
            for a in assertions:
                try:
                    res = self.client.evaluate_assertion(a)
                    assertion_results.append(res.model_dump())
                    if not res.passed:
                        all_passed = False
                except Exception as e:
                    assertion_results.append({"target": a.target, "passed": False, "error": str(e)})
                    all_passed = False

        duration_ms = (time.perf_counter() - start_time) * 1000.0

        # Query recent events
        recorded_events = []
        try:
            ev_res = self.client.query_events(limit=50)
            recorded_events = [e.model_dump() for e in ev_res.events]
        except Exception:
            pass

        recording = ScenarioRecording(
            recording_id=recording_id,
            scenario_name=name,
            timestamp=datetime.now(UTC).isoformat(),
            minecraft_version="1.21.1",
            world_name="Engineering_Autonomous_Test_World",
            fixture=fixture.model_dump() if fixture else None,
            actions=executed_actions,
            recorded_events=recorded_events,
            initial_snapshot=initial_snap,
            final_snapshot=final_snap,
            assertions=assertion_results,
            passed=all_passed,
            duration_ms=duration_ms,
        )

        self._save_recording(recording)
        return recording

    def replay_scenario(
        self,
        recording_id: str,
        tolerance_ms: int = 150,
        strict_state_check: bool = True,
    ) -> ReplayReport:
        """Replays a previously recorded scenario and compares state deltas to detect non-determinism."""
        recording = self._load_recording(recording_id)
        if not recording:
            return ReplayReport(
                recording_id=recording_id,
                scenario_name="UNKNOWN",
                timestamp=datetime.now(UTC).isoformat(),
                success=False,
                repeatability_score=0.0,
                classification="FAILED_DIVERGENCE",
                duration_ms=0.0,
                state_divergences=[f"Recording file for ID {recording_id} not found"],
            )

        start_time = time.perf_counter()

        # Security check: verify we are in an isolated test world
        status = self.client.get_status()
        mc = getattr(status, "minecraft", None)
        mc_world = getattr(mc, "world_name", None) if mc is not None else None
        world_name = mc_world if isinstance(mc_world, str) else getattr(status, "world_name", "")
        if not isinstance(world_name, str) or world_name not in {
            "Engineering_Autonomous_Test_World",
            "Benchmark_Test_World",
            "Flat_Stress_Testing",
        }:
            raise RuntimeError(
                f"Quarantine violation: Attempted to replay test in productive world '{world_name}'!"
            )

        # 1. Restore fixture if recorded
        if recording.fixture:
            try:
                fix_req = TestFixtureSetupRequest(**recording.fixture)
                self.client.setup_test_fixture(fix_req)
            except Exception as e:
                logger.warning("Could not set up fixture during replay: %s", e)

        # 2. Dispatch actions sequentially matching relative offsets
        action_start = time.perf_counter()
        for action_data in recording.actions:
            action = RecordedAction(**action_data) if isinstance(action_data, dict) else action_data
            current_offset = int((time.perf_counter() - action_start) * 1000)
            if action.offset_ms > current_offset:
                time.sleep((action.offset_ms - current_offset) / 1000.0)
            self._dispatch_action(action)

        # 3. Capture replay snapshot
        replay_snap = None
        try:
            snap = self.client.capture_temporal_snapshot(f"{recording.scenario_name}_replay_post")
            replay_snap = snap.model_dump()
        except Exception:
            pass

        # 4. Evaluate assertions
        assertion_results: list[AssertionResult] = []
        all_passed = True
        for a_data in recording.assertions:
            comp_op = a_data.get("comparison_op") or a_data.get("operator", "EQUALS")
            req = AssertionRequest(
                target=a_data.get("target", ""),
                expected_value=str(a_data.get("expected_value", "")),
                comparison_op=comp_op,
            )
            try:
                res = self.client.evaluate_assertion(req)
                assertion_results.append(res)
                if not res.passed:
                    all_passed = False
            except Exception as e:
                from bridge_companion.perception_models import PerceptionMetadata
                assertion_results.append(
                    AssertionResult(
                        assertion_type="STATE",
                        target=req.target,
                        passed=False,
                        actual_value="ERROR",
                        expected_value=str(req.expected_value),
                        comparison_op=getattr(req, "comparison_op", "EQUALS"),
                        message=f"Evaluation error: {e}",
                        evaluated_tick=0,
                        metadata=PerceptionMetadata(timestamp=int(time.time()), tick=0, adapter_type="UNKNOWN"),
                    )
                )
                all_passed = False

        duration_ms = (time.perf_counter() - start_time) * 1000.0

        # 5. Detect state divergences
        divergences: list[str] = []
        if strict_state_check and recording.final_snapshot and replay_snap:
            rec_player = recording.final_snapshot.get("player") or recording.final_snapshot.get("player_state") or {}
            rep_player = replay_snap.get("player") or replay_snap.get("player_state") or {}
            if rec_player and rep_player:
                # Compare health
                rec_hp = rec_player.get("health", 0.0)
                rep_hp = rep_player.get("health", 0.0)
                if abs(rec_hp - rep_hp) > 0.01:
                    divergences.append(
                        f"Player health mismatch: recorded {rec_hp}, replay {rep_hp}"
                    )
                # Compare coords with tolerance
                rec_pos = rec_player.get("position", {}) if isinstance(rec_player.get("position"), dict) else {}
                rep_pos = rep_player.get("position", {}) if isinstance(rep_player.get("position"), dict) else {}
                for coord in ("x", "y", "z"):
                    rec_c = rec_pos.get(coord, rec_player.get(coord, 0.0))
                    rep_c = rep_pos.get(coord, rep_player.get(coord, 0.0))
                    if abs(rec_c - rep_c) > 0.5:
                        divergences.append(
                            f"Player {coord} coordinate drifted: recorded {rec_c:.2f}, replay {rep_c:.2f}"
                        )

        # Calculate repeatability score
        repeatability = max(0.0, 1.0 - len(divergences) * 0.2) if divergences else (1.0 if all_passed else 0.5)

        if repeatability >= 0.95 and all_passed:
            classification = "DETERMINISTIC"
        elif repeatability >= 0.70:
            classification = "STOCHASTIC"
        else:
            classification = "FAILED_DIVERGENCE"

        return ReplayReport(
            recording_id=recording_id,
            scenario_name=recording.scenario_name,
            timestamp=datetime.now(UTC).isoformat(),
            success=all_passed and (repeatability >= 0.70),
            repeatability_score=round(repeatability, 2),
            classification=classification,
            duration_ms=duration_ms,
            state_divergences=divergences,
            assertion_results=assertion_results,
        )

    def _dispatch_action(self, action: RecordedAction) -> None:
        p = action.parameters
        t = action.action_type.upper()
        if t == "INPUT":
            self.client.apply_player_input(
                forward=p.get("forward", 0.0),
                sideways=p.get("sideways", 0.0),
                jump=p.get("jump", False),
                sneak=p.get("sneak", False),
                sprint=p.get("sprint", False),
                duration_ms=p.get("duration_ms", 100),
            )
        elif t == "LOOK_AT":
            self.client.look_at(x=p.get("x", 0.0), y=p.get("y", 64.0), z=p.get("z", 0.0))
        elif t == "CLICK_GUI":
            self.client.click_gui_button(
                widget_index=p.get("widget_index", 0),
                widget_label=p.get("widget_label", ""),
            )
        elif t == "MINE_BLOCK":
            self.client.mine_block(
                x=p.get("x", 0),
                y=p.get("y", 64),
                z=p.get("z", 0),
                duration_ms=p.get("duration_ms", 500),
            )
        elif t == "PLACE_BLOCK":
            self.client.place_block(
                x=p.get("x", 0),
                y=p.get("y", 64),
                z=p.get("z", 0),
                face=p.get("face", "UP"),
            )
        elif t == "COMMAND":
            self.client.execute_command(p.get("command", "/say ping"))
        elif t == "EQUIP":
            self.client.equip_item(
                source_slot=p.get("source_slot", 0),
                destination=p.get("destination", "MAIN_HAND"),
            )

    def _save_recording(self, recording: ScenarioRecording) -> None:
        path = self.storage_dir / f"{recording.recording_id}.json"
        path.write_text(json.dumps(asdict(recording), indent=2), encoding="utf-8")

    def _load_recording(self, recording_id: str) -> ScenarioRecording | None:
        # Try direct or glob
        path = self.storage_dir / f"{recording_id}.json"
        if not path.exists():
            matches = list(self.storage_dir.glob(f"*{recording_id}*.json"))
            if matches:
                path = matches[0]
            else:
                return None
        try:
            data = json.loads(path.read_text(encoding="utf-8"))
            return ScenarioRecording(**data)
        except Exception:
            return None

    def list_recordings(self) -> list[dict[str, Any]]:
        recordings = []
        for f in self.storage_dir.glob("*.json"):
            try:
                data = json.loads(f.read_text(encoding="utf-8"))
                recordings.append({
                    "recording_id": data.get("recording_id", f.stem),
                    "scenario_name": data.get("scenario_name", "UNKNOWN"),
                    "timestamp": data.get("timestamp", ""),
                    "passed": data.get("passed", False),
                    "duration_ms": data.get("duration_ms", 0.0),
                    "action_count": len(data.get("actions", [])),
                })
            except Exception:
                pass
        return recordings
