"""Performance Regression Finder for Minecraft Engineering Bridge 4.1.

Statistical comparison of frametimes, 1%-Low, P95/P99, MSPT, TPS, JVM GC pauses,
JFR hotspot traces, and Bridge overhead across Git commits and builds.
"""

from __future__ import annotations

import logging
import math
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from typing import Any, Dict, List, Optional

logger = logging.getLogger("RegressionFinder")


@dataclass
class PerformanceProfile:
    build_id: str
    git_commit: Optional[str] = None
    timestamp: Optional[str] = None
    mean_fps: float = 60.0
    p1_low_fps: float = 45.0
    p95_frametime_ms: float = 18.0
    p99_frametime_ms: float = 22.0
    frametime_jitter_ms: float = 1.5
    mean_mspt: float = 15.0
    p95_mspt: float = 25.0
    mean_tps: float = 20.0
    tick_spike_count: int = 0  # Ticks > 50ms
    heap_used_mb: float = 512.0
    gc_pause_total_ms: float = 10.0
    gc_pause_count: int = 1
    bridge_overhead_ms: float = 0.2
    jfr_hotspots: List[str] = field(default_factory=list)


@dataclass
class MetricDelta:
    metric_name: str
    baseline_value: float
    target_value: float
    delta_value: float
    delta_percent: float
    status: str  # IMPROVED, STABLE, DEGRADED, REGRESSION
    is_regression: bool = False
    threshold_percent: float = 15.0


@dataclass
class RegressionAnalysisReport:
    timestamp: str
    baseline_build_id: str
    target_build_id: str
    verdict: str  # PASS_OPTIMAL, MINOR_DEGRADATION, REGRESSION_DETECTED, CRITICAL_PERF_FAILURE
    summary: str
    metric_deltas: List[MetricDelta] = field(default_factory=list)
    regressed_metrics: List[str] = field(default_factory=list)
    hypothesized_causes: List[str] = field(default_factory=list)


class PerformanceRegressionFinder:
    """Analyzes and compares performance telemetry across builds to detect regressions."""

    DEFAULT_THRESHOLDS = {
        "mean_fps": 10.0,  # >10% drop
        "p1_low_fps": 15.0,  # >15% drop
        "mean_mspt": 15.0,  # >15% increase
        "p95_mspt": 20.0,  # >20% increase
        "heap_used_mb": 25.0,  # >25% increase
        "gc_pause_total_ms": 30.0,  # >30% increase
        "bridge_overhead_ms": 50.0,  # >50% increase
    }

    def compare_profiles(
        self,
        baseline: PerformanceProfile,
        target: PerformanceProfile,
        custom_thresholds: Optional[Dict[str, float]] = None,
    ) -> RegressionAnalysisReport:
        thresholds = {**self.DEFAULT_THRESHOLDS, **(custom_thresholds or {})}
        deltas: List[MetricDelta] = []
        regressed_metrics: List[str] = []
        hypotheses: List[str] = []

        # 1. Compare FPS (higher is better)
        fps_delta = self._evaluate_metric(
            "mean_fps",
            baseline.mean_fps,
            target.mean_fps,
            higher_is_better=True,
            threshold_percent=thresholds.get("mean_fps", 10.0),
        )
        deltas.append(fps_delta)
        if fps_delta.is_regression:
            regressed_metrics.append("mean_fps")

        # 2. Compare 1%-Low FPS (higher is better)
        p1_delta = self._evaluate_metric(
            "p1_low_fps",
            baseline.p1_low_fps,
            target.p1_low_fps,
            higher_is_better=True,
            threshold_percent=thresholds.get("p1_low_fps", 15.0),
        )
        deltas.append(p1_delta)
        if p1_delta.is_regression:
            regressed_metrics.append("p1_low_fps")
            hypotheses.append("Significant 1%-Low FPS drop indicates micro-stutters or GC frame drops.")

        # 3. Compare MSPT (lower is better)
        mspt_delta = self._evaluate_metric(
            "mean_mspt",
            baseline.mean_mspt,
            target.mean_mspt,
            higher_is_better=False,
            threshold_percent=thresholds.get("mean_mspt", 15.0),
        )
        deltas.append(mspt_delta)
        if mspt_delta.is_regression:
            regressed_metrics.append("mean_mspt")
            hypotheses.append(
                f"Tick duration increased by {mspt_delta.delta_percent:.1f}%. "
                "Check recent tick event listeners and world iteration loops."
            )

        # 4. Compare P95 MSPT
        p95_mspt_delta = self._evaluate_metric(
            "p95_mspt",
            baseline.p95_mspt,
            target.p95_mspt,
            higher_is_better=False,
            threshold_percent=thresholds.get("p95_mspt", 20.0),
        )
        deltas.append(p95_mspt_delta)
        if p95_mspt_delta.is_regression:
            regressed_metrics.append("p95_mspt")

        # 5. Compare JVM Heap & GC
        gc_delta = self._evaluate_metric(
            "gc_pause_total_ms",
            baseline.gc_pause_total_ms,
            target.gc_pause_total_ms,
            higher_is_better=False,
            threshold_percent=thresholds.get("gc_pause_total_ms", 30.0),
        )
        deltas.append(gc_delta)
        if gc_delta.is_regression:
            regressed_metrics.append("gc_pause_total_ms")
            hypotheses.append(
                f"GC pause duration expanded by {gc_delta.delta_percent:.1f}%. "
                "Probable memory allocation churn in hot loops."
            )

        # 6. Compare Bridge Overhead
        bridge_delta = self._evaluate_metric(
            "bridge_overhead_ms",
            baseline.bridge_overhead_ms,
            target.bridge_overhead_ms,
            higher_is_better=False,
            threshold_percent=thresholds.get("bridge_overhead_ms", 50.0),
        )
        deltas.append(bridge_delta)
        if bridge_delta.is_regression:
            regressed_metrics.append("bridge_overhead_ms")
            hypotheses.append("Bridge instrumentation overhead increased significantly. Check ring buffer locks.")

        # Determine overall verdict
        if target.mean_mspt > 50.0 or target.mean_tps < 15.0:
            verdict = "CRITICAL_PERF_FAILURE"
            summary = "Target build cannot sustain real-time 20 TPS gameplay. Critical performance regression."
        elif len(regressed_metrics) >= 2:
            verdict = "REGRESSION_DETECTED"
            summary = f"Performance regression detected across {len(regressed_metrics)} metrics: {', '.join(regressed_metrics)}."
        elif len(regressed_metrics) == 1:
            verdict = "MINOR_DEGRADATION"
            summary = f"Minor degradation detected in {regressed_metrics[0]}."
        else:
            verdict = "PASS_OPTIMAL"
            summary = "Performance metrics are stable within expected thresholds."

        return RegressionAnalysisReport(
            timestamp=datetime.now(timezone.utc).isoformat(),
            baseline_build_id=baseline.build_id,
            target_build_id=target.build_id,
            verdict=verdict,
            summary=summary,
            metric_deltas=deltas,
            regressed_metrics=regressed_metrics,
            hypothesized_causes=hypotheses,
        )

    def _evaluate_metric(
        self,
        name: str,
        baseline_val: float,
        target_val: float,
        higher_is_better: bool,
        threshold_percent: float,
    ) -> MetricDelta:
        base = max(baseline_val, 0.0001)
        delta = target_val - baseline_val
        delta_pct = (delta / base) * 100.0

        if higher_is_better:
            # Drop is negative delta_pct
            if delta_pct < -threshold_percent:
                status = "REGRESSION"
                is_reg = True
            elif delta_pct < -5.0:
                status = "DEGRADED"
                is_reg = False
            elif delta_pct > 5.0:
                status = "IMPROVED"
                is_reg = False
            else:
                status = "STABLE"
                is_reg = False
        else:
            # Increase is positive delta_pct
            if delta_pct > threshold_percent:
                status = "REGRESSION"
                is_reg = True
            elif delta_pct > 5.0:
                status = "DEGRADED"
                is_reg = False
            elif delta_pct < -5.0:
                status = "IMPROVED"
                is_reg = False
            else:
                status = "STABLE"
                is_reg = False

        return MetricDelta(
            metric_name=name,
            baseline_value=baseline_val,
            target_value=target_val,
            delta_value=round(delta, 3),
            delta_percent=round(delta_pct, 2),
            status=status,
            is_regression=is_reg,
            threshold_percent=threshold_percent,
        )
