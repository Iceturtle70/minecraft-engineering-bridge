"""Unit and Integration tests for the Benchmark Engine and HTML Reporter."""

import pathlib

from bridge_companion.benchmark_engine import BenchmarkEngine
from bridge_companion.benchmark_models import BenchmarkConfig, RunResult
from bridge_companion.client import BridgeClient
from bridge_companion.html_reporter import (
    generate_svg_frametimes_chart,
)


def test_benchmark_config_validation():
    cfg = BenchmarkConfig(
        test_id="test-validation-01",
        warmup_seconds=1.0,
        measurement_seconds=5.0,
        repetitions=3,
    )
    assert cfg.test_id == "test-validation-01"
    assert cfg.repetitions == 3
    assert cfg.warmup_seconds == 1.0


def test_aggregate_metrics_calculation(tmp_path):
    engine = BenchmarkEngine(client=None, output_base_dir=tmp_path)

    # Synthetic runs: 100 FPS and 110 FPS
    run1 = RunResult(
        run_index=0,
        duration_seconds=10.0,
        total_frames=1000,
        average_fps=100.0,
        p50_frametime_ms=10.0,
        p90_frametime_ms=12.0,
        p95_frametime_ms=13.0,
        p99_frametime_ms=15.0,
        p99_9_frametime_ms=18.0,
        low_1_percent_fps=80.0,
        low_0_1_percent_fps=70.0,
        avg_gpu_utilization_percent=50.0,
        max_gpu_temperature_celsius=60,
        avg_gpu_power_watts=150.0,
        avg_cpu_percent=25.0,
    )
    run2 = RunResult(
        run_index=1,
        duration_seconds=10.0,
        total_frames=1100,
        average_fps=110.0,
        p50_frametime_ms=9.0,
        p90_frametime_ms=11.0,
        p95_frametime_ms=12.0,
        p99_frametime_ms=14.0,
        p99_9_frametime_ms=16.0,
        low_1_percent_fps=88.0,
        low_0_1_percent_fps=78.0,
        avg_gpu_utilization_percent=55.0,
        max_gpu_temperature_celsius=62,
        avg_gpu_power_watts=160.0,
        avg_cpu_percent=30.0,
    )

    agg = engine._aggregate_metrics([run1, run2])

    # Mean FPS: (100 + 110) / 2 = 105.0
    assert agg["average_fps"].mean == 105.0
    # Variance: ((100-105)^2 + (110-105)^2) / 1 = 50. Std Dev = sqrt(50) = 7.071
    assert abs(agg["average_fps"].std_dev - 7.07) < 0.05
    # CV%: (7.071 / 105.0) * 100 = 6.73%
    assert abs(agg["average_fps"].cv_percent - 6.73) < 0.1

    assert agg["low_1_percent_fps"].mean == 84.0
    assert agg["p99_frametime_ms"].mean == 14.5


def test_svg_chart_generation():
    runs = [
        RunResult(
            run_index=0,
            duration_seconds=5.0,
            total_frames=500,
            average_fps=120.0,
            p50_frametime_ms=8.3,
            p90_frametime_ms=9.0,
            p95_frametime_ms=10.0,
            p99_frametime_ms=12.0,
            p99_9_frametime_ms=14.0,
            low_1_percent_fps=95.0,
            low_0_1_percent_fps=80.0,
            avg_gpu_utilization_percent=40.0,
            max_gpu_temperature_celsius=55,
            avg_gpu_power_watts=120.0,
            avg_cpu_percent=15.0,
        )
    ]
    svg = generate_svg_frametimes_chart(runs)
    assert "<svg" in svg
    assert "</svg>" in svg
    assert "polyline" in svg
    assert "60 FPS" in svg


def test_e2e_benchmark_suite_execution(bridge_java_server, tmp_path):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = BenchmarkEngine(client=client, output_base_dir=tmp_path)

    config = BenchmarkConfig(
        test_id="test-e2e-bench-01",
        description="E2E Automated Benchmark Test",
        hypothesis="Validates multi-run execution and reporting",
        warmup_seconds=0.5,
        measurement_seconds=1.0,
        repetitions=2,
        cooldown_seconds=0.1,
    )

    report = engine.run(config)

    assert report.test_id == "test-e2e-bench-01"
    assert len(report.runs) == 2
    assert report.quality_assessment in ["PASSED", "HIGH_VARIANCE"]
    assert "average_fps" in report.aggregated
    assert "low_1_percent_fps" in report.aggregated

    # Verify JSON report file
    json_file = pathlib.Path(report.json_report_path)
    assert json_file.exists()
    content = json_file.read_text(encoding="utf-8")
    assert "test-e2e-bench-01" in content
    assert "aggregated" in content

    # Verify HTML report file
    html_file = pathlib.Path(report.html_report_path)
    assert html_file.exists()
    html_text = html_file.read_text(encoding="utf-8")
    assert "<!DOCTYPE html>" in html_text
    assert "test-e2e-bench-01" in html_text
    assert "Average FPS" in html_text
    assert "1% Low FPS" in html_text
    assert "<svg" in html_text
