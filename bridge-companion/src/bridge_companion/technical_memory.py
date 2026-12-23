"""Technical Memory Engine for Minecraft Engineering Bridge 4.1.

Tracks test executions, failure signatures, regression metrics, empirical evidence records,
and capability verification histories with bounded retention and privacy scrubbing.
"""

from __future__ import annotations

import json
import re
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional


@dataclass
class FailureSignature:
    test_name: str
    error_message: str
    assertion_type: Optional[str] = None
    target: Optional[str] = None
    tick: Optional[int] = None


@dataclass
class EvidenceRecord:
    evidence_id: str
    timestamp: str
    claim: str
    evidence_type: str  # TEST_ASSERTION, MOD_TRACE, TEMPORAL_SNAPSHOT, PERFORMANCE_METRIC, ROOT_CAUSE
    status: str  # CONFIRMED, PROBABLE, HYPOTHETICAL, REFUTED
    git_commit: Optional[str] = None
    trace_id: Optional[str] = None
    snapshot_hash: Optional[str] = None
    data: Dict[str, Any] = field(default_factory=dict)


@dataclass
class RunRecord:
    run_id: str
    timestamp: str
    suite_name: str
    git_commit: Optional[str]
    total_tests: int
    passed_tests: int
    failed_tests: int
    duration_seconds: float
    mean_mspt: Optional[float] = None
    tps: Optional[float] = None
    failures: List[Dict[str, Any]] = field(default_factory=list)
    capabilities_verified: List[str] = field(default_factory=list)
    evidence_ids: List[str] = field(default_factory=list)


def _scrub_sensitive_info(val: Any) -> Any:
    """Recursively scrub tokens, secrets, passwords, and sensitive credentials."""
    if isinstance(val, str):
        # Scrub tokens / secrets
        val = re.sub(r"(token|secret|password|bearer|auth)[=:\s]+[A-Za-z0-9_\-\.]{8,}", r"\1=[REDACTED]", val, flags=re.IGNORECASE)
        return val
    elif isinstance(val, dict):
        cleaned = {}
        for k, v in val.items():
            if any(s in k.lower() for s in ("token", "secret", "password", "auth", "credential")):
                cleaned[k] = "[REDACTED]"
            else:
                cleaned[k] = _scrub_sensitive_info(v)
        return cleaned
    elif isinstance(val, list):
        return [_scrub_sensitive_info(item) for item in val]
    return val


class TechnicalMemoryEngine:
    """Manages persistent technical memory, empirical evidence, and regression detection."""

    def __init__(self, memory_path: Optional[Path] = None, max_runs: int = 200, max_evidence: int = 500):
        self.memory_path = memory_path or Path("./technical_memory.json")
        self.max_runs = max_runs
        self.max_evidence = max_evidence
        self.records: List[RunRecord] = []
        self.evidence: List[EvidenceRecord] = []
        self._load()

    def _load(self) -> None:
        if self.memory_path.exists():
            try:
                data = json.loads(self.memory_path.read_text(encoding="utf-8"))
                self.records = [RunRecord(**r) for r in data.get("runs", [])]
                self.evidence = [EvidenceRecord(**e) for e in data.get("evidence", [])]
            except Exception:
                self.records = []
                self.evidence = []

    def save(self) -> None:
        try:
            # Enforce bounded retention
            if len(self.records) > self.max_runs:
                self.records = self.records[-self.max_runs :]
            if len(self.evidence) > self.max_evidence:
                self.evidence = self.evidence[-self.max_evidence :]

            data = {
                "version": "4.1.0",
                "last_updated": datetime.now(timezone.utc).isoformat(),
                "total_runs": len(self.records),
                "total_evidence": len(self.evidence),
                "runs": [asdict(r) for r in self.records],
                "evidence": [asdict(e) for e in self.evidence],
            }
            # Scrub sensitive data before persisting
            sanitized = _scrub_sensitive_info(data)
            self.memory_path.write_text(json.dumps(sanitized, indent=2), encoding="utf-8")
        except Exception:
            pass

    def record_run(
        self,
        run_id: str,
        suite_name: str,
        total: int,
        passed: int,
        failed: int,
        duration: float,
        git_commit: Optional[str] = None,
        mean_mspt: Optional[float] = None,
        tps: Optional[float] = None,
        failures: Optional[List[FailureSignature]] = None,
        capabilities: Optional[List[str]] = None,
        evidence_ids: Optional[List[str]] = None,
    ) -> RunRecord:
        record = RunRecord(
            run_id=run_id,
            timestamp=datetime.now(timezone.utc).isoformat(),
            suite_name=suite_name,
            git_commit=git_commit,
            total_tests=total,
            passed_tests=passed,
            failed_tests=failed,
            duration_seconds=duration,
            mean_mspt=mean_mspt,
            tps=tps,
            failures=[asdict(f) for f in (failures or [])],
            capabilities_verified=capabilities or [],
            evidence_ids=evidence_ids or [],
        )
        self.records.append(record)
        self.save()
        return record

    def store_evidence(
        self,
        claim: str,
        evidence_type: str,
        data: Dict[str, Any],
        status: str = "CONFIRMED",
        git_commit: Optional[str] = None,
        trace_id: Optional[str] = None,
        snapshot_hash: Optional[str] = None,
        evidence_id: Optional[str] = None,
    ) -> EvidenceRecord:
        """Stores an empirical evidence record linking claims to concrete diagnostic data."""
        if not evidence_id:
            evidence_id = f"ev_{int(datetime.now(timezone.utc).timestamp() * 1000)}"

        record = EvidenceRecord(
            evidence_id=evidence_id,
            timestamp=datetime.now(timezone.utc).isoformat(),
            claim=claim,
            evidence_type=evidence_type,
            status=status,
            git_commit=git_commit,
            trace_id=trace_id,
            snapshot_hash=snapshot_hash,
            data=_scrub_sensitive_info(data),
        )
        self.evidence.append(record)
        self.save()
        return record

    def check_regression(self, current_mean_mspt: float, threshold_percent: float = 20.0) -> Optional[Dict[str, Any]]:
        """Compares current mean MSPT with baseline from previous successful runs."""
        mspts = [r.mean_mspt for r in self.records if r.failed_tests == 0 and r.mean_mspt is not None]
        if not mspts:
            return None
        baseline = sum(mspts) / len(mspts)
        if current_mean_mspt > baseline * (1.0 + threshold_percent / 100.0):
            return {
                "regression_detected": True,
                "current_mspt": current_mean_mspt,
                "baseline_mspt": baseline,
                "increase_percent": round(((current_mean_mspt - baseline) / baseline) * 100.0, 2),
            }
        return {
            "regression_detected": False,
            "current_mspt": current_mean_mspt,
            "baseline_mspt": baseline,
        }

    def query_evidence(
        self,
        query: Optional[str] = None,
        evidence_type: Optional[str] = None,
        status: Optional[str] = None,
        limit: int = 50,
    ) -> List[EvidenceRecord]:
        results: List[EvidenceRecord] = []
        q = query.lower() if query else None

        for ev in reversed(self.evidence):
            if evidence_type and ev.evidence_type.upper() != evidence_type.upper():
                continue
            if status and ev.status.upper() != status.upper():
                continue
            if q and not (q in ev.claim.lower() or (ev.git_commit and q in ev.git_commit.lower()) or (ev.trace_id and q in ev.trace_id.lower())):
                continue
            results.append(ev)
            if len(results) >= limit:
                break
        return results

    def query_runs(
        self,
        suite_name: Optional[str] = None,
        git_commit: Optional[str] = None,
        only_failures: bool = False,
        limit: int = 50,
    ) -> List[RunRecord]:
        results: List[RunRecord] = []
        for r in reversed(self.records):
            if suite_name and suite_name.lower() not in r.suite_name.lower():
                continue
            if git_commit and r.git_commit != git_commit:
                continue
            if only_failures and r.failed_tests == 0:
                continue
            results.append(r)
            if len(results) >= limit:
                break
        return results

    def get_summary(self) -> Dict[str, Any]:
        return {
            "version": "4.1.0",
            "total_runs": len(self.records),
            "total_evidence": len(self.evidence),
            "latest_run": asdict(self.records[-1]) if self.records else None,
            "total_failures_logged": sum(r.failed_tests for r in self.records),
        }

    def export_markdown_report(self) -> str:
        """Exports a human and agent-readable summary of memory and recent evidence."""
        lines = [
            "# Technical Memory & Evidence Report (Bridge 4.1)",
            f"- **Last Updated:** {datetime.now(timezone.utc).isoformat()}",
            f"- **Total Recorded Test Runs:** {len(self.records)}",
            f"- **Total Empirical Evidence Records:** {len(self.evidence)}",
            "",
            "## Recent Test Runs",
        ]
        if not self.records:
            lines.append("*(No test runs recorded)*")
        else:
            lines.append("| Run ID | Suite | Timestamp | Passed | Failed | Duration (s) | Mean MSPT | Commit |")
            lines.append("| --- | --- | --- | --- | --- | --- | --- | --- |")
            for r in self.records[-10:]:
                mspt = f"{r.mean_mspt:.2f}" if r.mean_mspt is not None else "N/A"
                commit = r.git_commit[:7] if r.git_commit else "N/A"
                lines.append(f"| {r.run_id} | {r.suite_name} | {r.timestamp[:19]} | {r.passed_tests} | {r.failed_tests} | {r.duration_seconds:.2f} | {mspt} | {commit} |")

        lines.extend(["", "## Recent Evidence Records"])
        if not self.evidence:
            lines.append("*(No evidence recorded)*")
        else:
            lines.append("| Evidence ID | Type | Status | Claim | Commit | Trace |")
            lines.append("| --- | --- | --- | --- | --- | --- |")
            for ev in self.evidence[-10:]:
                commit = ev.git_commit[:7] if ev.git_commit else "N/A"
                trace = ev.trace_id or "N/A"
                lines.append(f"| {ev.evidence_id} | {ev.evidence_type} | {ev.status} | {ev.claim[:45]} | {commit} | {trace} |")

        return "\n".join(lines)
