"""Data models for Benchmark Engine configuration, run execution, and aggregated reports."""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, Field


class BenchmarkConfig(BaseModel):
    """Specification of an automated benchmark execution."""

    test_id: str = Field(description="Unique identifier for the benchmark")
    description: str = Field(
        default="", description="Detailed human-readable description"
    )
    hypothesis: str | None = Field(
        default=None, description="Expected outcome or hypothesis"
    )
    warmup_seconds: float = Field(
        default=3.0, ge=0.5, description="Duration of the warmup phase"
    )
    measurement_seconds: float = Field(
        default=10.0, ge=1.0, description="Duration of the measurement phase"
    )
    repetitions: int = Field(
        default=3, ge=1, le=20, description="Number of independent test runs"
    )
    cooldown_seconds: float = Field(
        default=1.0, ge=0.0, description="Cooldown between repetitions"
    )
    target_scenario: str = Field(
        default="Standard Test Scenario", description="Scenario or scene name"
    )
    max_acceptable_jitter_ms: float | None = Field(
        default=None, description="Quality limit for frametime jitter"
    )
    enable_jfr: bool = Field(
        default=False,
        description="Whether to automatically run Java Flight Recorder during runs",
    )
    world_name: str | None = Field(
        default=None, description="Optional world name to automatically load"
    )
    auto_join_world: bool = Field(
        default=True,
        description="Whether to automatically join world_name if not already in game",
    )
    leave_world_after: bool = Field(
        default=False,
        description="Whether to disconnect from world after benchmark suite finishes",
    )


class RunResult(BaseModel):
    """Metrics and artifacts from a single benchmark repetition."""

    run_index: int
    duration_seconds: float
    total_frames: int
    average_fps: float
    p50_frametime_ms: float
    p90_frametime_ms: float
    p95_frametime_ms: float
    p99_frametime_ms: float
    p99_9_frametime_ms: float
    low_1_percent_fps: float
    low_0_1_percent_fps: float
    avg_gpu_utilization_percent: float
    max_gpu_temperature_celsius: int
    avg_gpu_power_watts: float
    avg_cpu_percent: float
    frametimes_csv_path: str | None = None
    telemetry_csv_path: str | None = None
    jfr_dump_path: str | None = None


class AggregatedMetric(BaseModel):
    """Statistical summary across multiple repetitions."""

    mean: float
    std_dev: float
    min: float
    max: float
    cv_percent: float = Field(
        description="Coefficient of Variation: (std_dev / mean) * 100"
    )


class BenchmarkReport(BaseModel):
    """Complete consolidated benchmark report."""

    test_id: str
    timestamp_epoch_ms: int
    config: BenchmarkConfig
    baseline_environment: dict[str, Any]
    runs: list[RunResult]
    aggregated: dict[str, AggregatedMetric]
    quality_assessment: str = Field(description="PASSED, HIGH_VARIANCE, or FAILED")
    quality_notes: list[str] = Field(default_factory=list)
    html_report_path: str | None = None
    json_report_path: str | None = None
