"""Tests for Bridge Doctor and Toolchain Management."""

from __future__ import annotations

import pathlib
from bridge_companion.bridge_doctor import BridgeDoctor, DiagnosticCheck, DoctorReport, RepairReport


def test_bridge_doctor_diagnose_offline():
    """Verify doctor runs diagnostic without errors even when live instance is offline."""
    doctor = BridgeDoctor()
    report = doctor.diagnose(check_live_network=False)

    assert isinstance(report, DoctorReport)
    assert report.total_checks >= 5
    assert report.passed_checks > 0

    check_names = {c.name for c in report.checks}
    assert "python_version" in check_names
    assert "java_runtime" in check_names
    assert "fabric_build_config" in check_names
    assert "security_loopback_binding" in check_names
    assert "professional_agent_skills" in check_names


def test_bridge_doctor_repair_dry_run():
    """Verify doctor repair executes dry run safely."""
    doctor = BridgeDoctor()
    rep = doctor.repair(targets=["sync_skills", "testbed_token", "testbed_options"], dry_run=True)

    assert isinstance(rep, RepairReport)
    assert rep.total_attempted == 3
    for r in rep.results:
        assert r.target in ("sync_skills", "testbed_token", "testbed_options")


def test_bridge_doctor_with_live_mock_server(bridge_java_server):
    """Verify doctor checks live server health endpoint."""
    doctor = BridgeDoctor(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    report = doctor.diagnose(check_live_network=True)

    assert isinstance(report, DoctorReport)
    conn_checks = [c for c in report.checks if c.category == "CONNECTIVITY"]
    assert len(conn_checks) >= 1
    health_check = next(c for c in conn_checks if c.name == "bridge_health_endpoint")
    assert health_check.passed is True
    assert health_check.data.get("status") == "UP"
