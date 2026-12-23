"""Tests for Performance Regression Finder."""

from __future__ import annotations

from bridge_companion.regression_finder import (
    PerformanceProfile,
    PerformanceRegressionFinder,
    RegressionAnalysisReport,
)


def test_regression_finder_detects_optimal_build():
    """Verify finder returns PASS_OPTIMAL when metrics are equivalent."""
    finder = PerformanceRegressionFinder()
    base = PerformanceProfile(build_id="v4.0.0", mean_fps=120.0, mean_mspt=15.0, p1_low_fps=90.0)
    target = PerformanceProfile(build_id="v4.1.0", mean_fps=125.0, mean_mspt=14.5, p1_low_fps=92.0)

    report = finder.compare_profiles(baseline=base, target=target)
    assert isinstance(report, RegressionAnalysisReport)
    assert report.verdict == "PASS_OPTIMAL"
    assert len(report.regressed_metrics) == 0


def test_regression_finder_detects_mspt_and_fps_regression():
    """Verify finder flags REGRESSION_DETECTED when multiple metrics degrade."""
    finder = PerformanceRegressionFinder()
    base = PerformanceProfile(
        build_id="commit_clean",
        mean_fps=120.0,
        p1_low_fps=85.0,
        mean_mspt=16.0,
        p95_mspt=22.0,
        gc_pause_total_ms=12.0,
    )
    # Target has high MSPT increase and FPS drop
    target = PerformanceProfile(
        build_id="commit_regressed",
        mean_fps=95.0,  # > 20% drop
        p1_low_fps=50.0,  # > 40% drop
        mean_mspt=26.0,  # > 60% increase
        p95_mspt=42.0,  # > 90% increase
        gc_pause_total_ms=35.0,  # > 190% increase
    )

    report = finder.compare_profiles(baseline=base, target=target)
    assert report.verdict in ("REGRESSION_DETECTED", "CRITICAL_PERF_FAILURE")
    assert "mean_fps" in report.regressed_metrics
    assert "mean_mspt" in report.regressed_metrics
    assert len(report.hypothesized_causes) >= 2


def test_regression_finder_detects_critical_failure():
    """Verify finder flags CRITICAL_PERF_FAILURE when MSPT exceeds 50ms budget."""
    finder = PerformanceRegressionFinder()
    base = PerformanceProfile(build_id="base", mean_mspt=20.0, mean_tps=20.0)
    target = PerformanceProfile(build_id="target", mean_mspt=58.0, mean_tps=12.5)

    report = finder.compare_profiles(baseline=base, target=target)
    assert report.verdict == "CRITICAL_PERF_FAILURE"
