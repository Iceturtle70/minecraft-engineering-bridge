"""Advanced Root Cause Analysis Engine for Minecraft Engineering Bridge 4.1.

Correlates Minecraft logs, Java exceptions, stacktraces, Fabric events, network packets,
Mixin data, mod interactions, tick telemetry, game state deltas, and Git diffs.
Classifies findings strictly into CONFIRMED, PROBABLE, and HYPOTHETICAL evidence tiers.
"""

from __future__ import annotations

import logging
import re
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional

logger = logging.getLogger("RootCauseAnalyzer")


@dataclass
class StackFrame:
    class_name: str
    method_name: str
    file_name: Optional[str] = None
    line_number: Optional[int] = None
    mod_id: Optional[str] = None
    is_mixin: bool = False


@dataclass
class ParsedException:
    exception_type: str
    message: str
    frames: List[StackFrame] = field(default_factory=list)
    root_cause_frame: Optional[StackFrame] = None
    involved_mods: List[str] = field(default_factory=list)


@dataclass
class CausalFinding:
    category: str  # EXCEPTION, MIXIN_CONFLICT, EVENT_SWALLOWING, TICK_STALL, PACKET_BURST, STATE_CORRUPTION
    confidence: str  # CONFIRMED, PROBABLE, HYPOTHETICAL
    title: str
    description: str
    empirical_evidence: Dict[str, Any] = field(default_factory=dict)
    recommended_fix: Optional[str] = None


@dataclass
class RootCauseReport:
    timestamp: str
    overall_confidence: str  # CONFIRMED, PROBABLE, HYPOTHETICAL, NONE
    primary_root_cause: Optional[str] = None
    involved_mods: List[str] = field(default_factory=list)
    findings: List[CausalFinding] = field(default_factory=list)
    parsed_exceptions: List[ParsedException] = field(default_factory=list)
    telemetry_correlations: Dict[str, Any] = field(default_factory=dict)


class RootCauseAnalyzer:
    """Multi-dimensional diagnostics engine correlating telemetry, logs, and stacktraces."""

    # Common mod package prefixes
    MOD_PACKAGE_PATTERNS = {
        "minecraft": r"^net\.minecraft\.",
        "fabric": r"^net\.fabricmc\.",
        "bridge": r"^net\.engineeringbridge\.",
        "example_bridge": r"^org\.example\.examplebridge\.",
        "accessories": r"^io\.wispforest\.accessories\.",
        "sodium": r"^me\.jellysquid\.mods\.sodium\.",
        "iris": r"^net\.irisshaders\.",
        "jei": r"^mezz\.jei\.",
    }

    def analyze(
        self,
        logs: Optional[List[str]] = None,
        raw_stacktrace: Optional[str] = None,
        recent_events: Optional[List[Dict[str, Any]]] = None,
        recent_packets: Optional[List[Dict[str, Any]]] = None,
        tick_diagnostics: Optional[Dict[str, Any]] = None,
        mod_trace: Optional[Dict[str, Any]] = None,
        temporal_diff: Optional[Dict[str, Any]] = None,
        git_diff_summary: Optional[str] = None,
    ) -> RootCauseReport:
        findings: List[CausalFinding] = []
        parsed_exceptions: List[ParsedException] = []
        involved_mods = set()

        # 1. Parse Stacktrace if present
        if raw_stacktrace:
            exc = self._parse_stacktrace(raw_stacktrace)
            if exc:
                parsed_exceptions.append(exc)
                involved_mods.update(exc.involved_mods)
                # Formulate CONFIRMED finding for direct exception
                findings.append(
                    CausalFinding(
                        category="EXCEPTION",
                        confidence="CONFIRMED",
                        title=f"Unhandled {exc.exception_type}: {exc.message}",
                        description=(
                            f"Direct crash caused by {exc.exception_type} in "
                            f"{exc.root_cause_frame.class_name}.{exc.root_cause_frame.method_name} "
                            f"(Line {exc.root_cause_frame.line_number})"
                            if exc.root_cause_frame
                            else f"Direct crash caused by {exc.exception_type}"
                        ),
                        empirical_evidence={
                            "exception_type": exc.exception_type,
                            "message": exc.message,
                            "root_frame": asdict(exc.root_cause_frame) if exc.root_cause_frame else None,
                            "involved_mods": exc.involved_mods,
                        },
                        recommended_fix=self._suggest_exception_fix(exc),
                    )
                )

        # 2. Inspect Minecraft Log lines for errors, warnings, and Mixin errors
        if logs:
            log_findings = self._analyze_logs(logs)
            findings.extend(log_findings)
            for f in log_findings:
                if "mod" in f.empirical_evidence:
                    involved_mods.add(f.empirical_evidence["mod"])

        # 3. Correlate Fabric Events (e.g. cancelled events, event handler chains)
        if recent_events:
            event_findings = self._analyze_events(recent_events)
            findings.extend(event_findings)

        # 4. Correlate Network Packets (bursts, abnormal frequencies, malformed payloads)
        if recent_packets:
            packet_findings = self._analyze_packets(recent_packets)
            findings.extend(packet_findings)

        # 5. Correlate Tick Diagnostics (MSPT spikes, TPS drops)
        telemetry_correlations = {}
        if tick_diagnostics:
            tick_findings = self._analyze_ticks(tick_diagnostics)
            findings.extend(tick_findings)
            telemetry_correlations["ticks"] = tick_diagnostics

        # 6. Correlate Mod Trace
        if mod_trace:
            involved_mods.update(mod_trace.get("involved_mods", []))
            if mod_trace.get("hypothesis"):
                findings.append(
                    CausalFinding(
                        category="MOD_INTERACTION",
                        confidence="PROBABLE" if mod_trace.get("verification_status") == "VERIFIED" else "HYPOTHETICAL",
                        title=f"Mod Interaction Trace: {mod_trace.get('action_name')}",
                        description=mod_trace.get("hypothesis", ""),
                        empirical_evidence=mod_trace,
                        recommended_fix=None,
                    )
                )

        # 7. Correlate Git Diff
        if git_diff_summary:
            telemetry_correlations["git_diff"] = git_diff_summary
            # If recent edits touch involved mods or files in stacktrace
            for m in list(involved_mods):
                if m in git_diff_summary.lower():
                    findings.append(
                        CausalFinding(
                            category="GIT_DIFF_CORRELATION",
                            confidence="PROBABLE",
                            title=f"Recent Code Change in {m} Correlates with Failure",
                            description=f"Git diff contains recent modifications affecting {m}",
                            empirical_evidence={"git_diff_summary": git_diff_summary},
                        )
                    )

        # Determine overall confidence
        conf_levels = [f.confidence for f in findings]
        if "CONFIRMED" in conf_levels:
            overall = "CONFIRMED"
        elif "PROBABLE" in conf_levels:
            overall = "PROBABLE"
        elif "HYPOTHETICAL" in conf_levels:
            overall = "HYPOTHETICAL"
        else:
            overall = "NONE"

        primary_cause = findings[0].title if findings else "No definitive failure identified"

        return RootCauseReport(
            timestamp=datetime.now(timezone.utc).isoformat(),
            overall_confidence=overall,
            primary_root_cause=primary_cause,
            involved_mods=sorted(list(involved_mods)),
            findings=findings,
            parsed_exceptions=parsed_exceptions,
            telemetry_correlations=telemetry_correlations,
        )

    def _parse_stacktrace(self, trace_text: str) -> Optional[ParsedException]:
        lines = [l.strip() for l in trace_text.strip().splitlines() if l.strip()]
        if not lines:
            return None

        # Extract root cause: if nested "Caused by:" blocks exist, prioritize the deepest cause
        caused_by_lines = [l for l in lines if l.startswith("Caused by:")]
        if caused_by_lines:
            deepest_cause = caused_by_lines[-1][10:].strip()
            if ":" in deepest_cause:
                parts = deepest_cause.split(":", 1)
                exc_type = parts[0].strip()
                msg = parts[1].strip()
            else:
                exc_type = deepest_cause
                msg = ""
        else:
            header = lines[0]
            if ":" in header:
                parts = header.split(":", 1)
                exc_type = parts[0].strip()
                msg = parts[1].strip()
            else:
                exc_type = header.strip()

        frames: List[StackFrame] = []
        frame_pattern = re.compile(
            r"^at\s+([\w\.\$]+)\.([\w\$<>\?]+)\((?:([\w\.-]+):(\d+)|(Native Method|Unknown Source))\)"
        )

        for line in lines[1:]:
            match = frame_pattern.match(line)
            if match:
                cls_name = match.group(1)
                method_name = match.group(2)
                file_name = match.group(3) or match.group(5)
                line_no = int(match.group(4)) if match.group(4) else None

                mod_id = self._infer_mod_id(cls_name)
                is_mixin = "mixin" in cls_name.lower() or "$handler$" in method_name.lower()

                frames.append(
                    StackFrame(
                        class_name=cls_name,
                        method_name=method_name,
                        file_name=file_name,
                        line_number=line_no,
                        mod_id=mod_id,
                        is_mixin=is_mixin,
                    )
                )

        # Identify root cause frame (first non-core java / first mod frame)
        root_frame = None
        for f in frames:
            if f.mod_id and f.mod_id not in ("minecraft", "fabric"):
                root_frame = f
                break
        if not root_frame and frames:
            root_frame = frames[0]

        involved = {f.mod_id for f in frames if f.mod_id and f.mod_id not in ("minecraft",)}

        return ParsedException(
            exception_type=exc_type,
            message=msg,
            frames=frames,
            root_cause_frame=root_frame,
            involved_mods=sorted(list(involved)),
        )

    def _infer_mod_id(self, class_name: str) -> Optional[str]:
        for mod, pat in self.MOD_PACKAGE_PATTERNS.items():
            if re.match(pat, class_name):
                return mod
        if "accessories" in class_name.lower():
            return "accessories"
        return None

    def _suggest_exception_fix(self, exc: ParsedException) -> str:
        t = exc.exception_type.lower()
        if "nullpointer" in t:
            return "Add null check or use Optional.ofNullable() before dereferencing."
        elif "classcast" in t:
            return "Verify instanceof or component types before casting."
        elif "nosuchmethod" in t or "noclassdef" in t:
            return "API incompatibility: Verify dependencies and mappings against Fabric 1.21.1."
        elif "mixin" in t:
            return "Mixin collision: Verify target method signature, injection point (At), and cancellable flag."
        return "Inspect stack trace line numbers and verify component contracts."

    def _analyze_logs(self, logs: List[str]) -> List[CausalFinding]:
        findings = []
        for line in logs:
            lower = line.lower()
            if "mixinapplyerror" in lower or "mixin transformer failed" in lower or "mixintransformer" in lower:
                findings.append(
                    CausalFinding(
                        category="MIXIN_CONFLICT",
                        confidence="CONFIRMED",
                        title="Mixin Transformation / Injection Failure",
                        description=f"Log recorded mixin crash: {line}",
                        empirical_evidence={"log_line": line},
                        recommended_fix="Check target method signature and Remap setting in mixin configuration.",
                    )
                )
            elif "cancelled without being cancellable" in lower:
                findings.append(
                    CausalFinding(
                        category="EVENT_SWALLOWING",
                        confidence="CONFIRMED",
                        title="Illegal Event Cancellation",
                        description=f"Event was cancelled without cancellable=true: {line}",
                        empirical_evidence={"log_line": line},
                        recommended_fix="Set cancellable = true in @Inject annotation.",
                    )
                )
            elif "duplicate registration" in lower or "already registered" in lower:
                findings.append(
                    CausalFinding(
                        category="REGISTRY_CONFLICT",
                        confidence="CONFIRMED",
                        title="Duplicate Identifier Registration",
                        description=f"Registry clash detected: {line}",
                        empirical_evidence={"log_line": line},
                        recommended_fix="Ensure Identifier namespace is unique and registration happens once in onInitialize().",
                    )
                )
        return findings

    def _analyze_events(self, events: List[Dict[str, Any]]) -> List[CausalFinding]:
        findings = []
        cancelled = [e for e in events if e.get("cancelled") is True]
        if cancelled:
            findings.append(
                CausalFinding(
                    category="EVENT_SWALLOWING",
                    confidence="PROBABLE",
                    title=f"{len(cancelled)} Cancelled Fabric Events Detected",
                    description=f"Events {set(e.get('event_name') for e in cancelled)} were intercepted and cancelled.",
                    empirical_evidence={"cancelled_events": cancelled[:5]},
                    recommended_fix="Check if event listeners have conflicting priority or unexpected cancellation logic.",
                )
            )
        return findings

    def _analyze_packets(self, packets: List[Dict[str, Any]]) -> List[CausalFinding]:
        findings = []
        if len(packets) > 500:
            findings.append(
                CausalFinding(
                    category="PACKET_BURST",
                    confidence="PROBABLE",
                    title="Packet Telemetry Flood Detected",
                    description=f"Recorded {len(packets)} packets in short sample interval, potential bandwidth/desync hotspot.",
                    empirical_evidence={"packet_count": len(packets)},
                )
            )
        return findings

    def _analyze_ticks(self, tick_diag: Dict[str, Any]) -> List[CausalFinding]:
        findings = []
        mspt = tick_diag.get("mean_mspt") or tick_diag.get("mspt", 0.0)
        tps = tick_diag.get("tps", 20.0)
        if mspt > 50.0 or tps < 18.0:
            findings.append(
                CausalFinding(
                    category="TICK_STALL",
                    confidence="CONFIRMED",
                    title=f"Server Tick Stall Detected (MSPT: {mspt:.1f}ms, TPS: {tps:.1f})",
                    description="Game loop cannot sustain 20 TPS. MSPT exceeds Mojang 50ms budget.",
                    empirical_evidence={"mspt": mspt, "tps": tps},
                    recommended_fix="Inspect heavy tick listeners, unpooled object allocations, and JFR hot paths.",
                )
            )
        return findings
