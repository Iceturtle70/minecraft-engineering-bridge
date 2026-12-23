"""Deterministic Automated Test Harness for Minecraft Engineering Bridge 4.0.

Provides standard 7-phase test execution:
1. Preflight Verification
2. Pre-state Temporal Snapshot
3. Fixture Injection
4. Action Execution
5. Assertion Evaluation
6. Evidence & Diagnostic Capture
7. Teardown & Environment Cleanup
"""

from __future__ import annotations

import time
from typing import Any, Callable, Dict, List, Optional
from pydantic import BaseModel, Field

from .client import BridgeClient
from .testing_models import (
    AssertionRequest,
    AssertionResult,
    TestFixtureCleanupRequest,
    TestFixtureResult,
    TestFixtureSetupRequest,
    TemporalStateSnapshot,
)


class TestScenarioResult(BaseModel):
    __test__ = False
    scenario_name: str
    passed: bool
    duration_ms: float
    preflight_passed: bool
    fixture_applied: bool
    assertion_results: List[AssertionResult] = Field(default_factory=list)
    initial_snapshot: Optional[TemporalStateSnapshot] = None
    final_snapshot: Optional[TemporalStateSnapshot] = None
    cleanup_success: bool = True
    error_message: Optional[str] = None


class DeterministicTestHarness:
    """Executes deterministic test scenarios against Minecraft via Bridge 4.0."""

    def __init__(self, client: BridgeClient):
        self.client = client

    def run_scenario(
        self,
        name: str,
        fixture: Optional[TestFixtureSetupRequest] = None,
        action: Optional[Callable[[], Any]] = None,
        assertions: Optional[List[AssertionRequest]] = None,
        timeout_seconds: float = 10.0,
    ) -> TestScenarioResult:
        start_time = time.perf_counter()
        assertion_results: List[AssertionResult] = []
        fixture_applied = False
        initial_snap = None
        final_snap = None
        error_msg = None

        # 1. Preflight
        try:
            health = self.client.get_health()
            if health.status != "UP":
                return TestScenarioResult(
                    scenario_name=name,
                    passed=False,
                    duration_ms=(time.perf_counter() - start_time) * 1000,
                    preflight_passed=False,
                    fixture_applied=False,
                    error_message=f"Preflight failed: Bridge status is {health.status}",
                )
        except Exception as e:
            return TestScenarioResult(
                scenario_name=name,
                passed=False,
                duration_ms=(time.perf_counter() - start_time) * 1000,
                preflight_passed=False,
                fixture_applied=False,
                error_message=f"Preflight connection failed: {e}",
            )

        # 2. Pre-state Snapshot
        try:
            initial_snap = self.client.capture_temporal_snapshot(f"{name}_pre")
        except Exception:
            pass

        # 3. Fixture Injection
        fixture_id = fixture.fixture_id if fixture else f"fix_{int(time.time())}"
        if fixture:
            try:
                res = self.client.setup_test_fixture(fixture)
                fixture_applied = res.applied
            except Exception as e:
                return TestScenarioResult(
                    scenario_name=name,
                    passed=False,
                    duration_ms=(time.perf_counter() - start_time) * 1000,
                    preflight_passed=True,
                    fixture_applied=False,
                    error_message=f"Fixture setup failed: {e}",
                )

        # 4. Action Execution
        if action:
            try:
                action()
            except Exception as e:
                error_msg = f"Action failed: {e}"

        # 5. Assertion Evaluation
        all_passed = error_msg is None
        for req in (assertions or []):
            try:
                res = self.client.evaluate_assertion(req)
                assertion_results.append(res)
                if not res.passed:
                    all_passed = False
            except Exception as e:
                all_passed = False
                error_msg = f"Assertion call failed: {e}"

        # 6. Post-state Snapshot
        try:
            final_snap = self.client.capture_temporal_snapshot(f"{name}_post")
        except Exception:
            pass

        # 7. Teardown / Cleanup
        cleanup_ok = True
        if fixture:
            try:
                cl_res = self.client.cleanup_test_fixture(TestFixtureCleanupRequest(fixture_id=fixture_id))
                cleanup_ok = cl_res.applied
            except Exception:
                cleanup_ok = False

        duration = (time.perf_counter() - start_time) * 1000
        return TestScenarioResult(
            scenario_name=name,
            passed=all_passed,
            duration_ms=round(duration, 2),
            preflight_passed=True,
            fixture_applied=fixture_applied,
            assertion_results=assertion_results,
            initial_snapshot=initial_snap,
            final_snapshot=final_snap,
            cleanup_success=cleanup_ok,
            error_message=error_msg,
        )
