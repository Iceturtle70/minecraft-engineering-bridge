"""Automated Benchmark Engine for Minecraft Engineering Bridge."""

from __future__ import annotations

import csv
import json
import logging
import math
import pathlib
import time
from typing import Any

from bridge_companion.benchmark_models import (
    AggregatedMetric,
    BenchmarkConfig,
    BenchmarkReport,
    RunResult,
)
from bridge_companion.client import BridgeClient, BridgeClientError
from bridge_companion.html_reporter import render_html_report
from bridge_companion.telemetry import NvmlEngine, SystemEngine

logger = logging.getLogger("BenchmarkEngine")


class BenchmarkEngine:
    """State machine and runner for scientific, reproducible Minecraft benchmarks."""

    def __init__(self, client: BridgeClient, output_base_dir: pathlib.Path) -> None:
        self.client = client
        self.output_base_dir = output_base_dir
        self.output_base_dir.mkdir(parents=True, exist_ok=True)

    def run(self, config: BenchmarkConfig) -> BenchmarkReport:
        """Execute a complete benchmark suite according to the specification."""
        logger.info(f"=== Starting Benchmark Suite: {config.test_id} ===")
        test_dir = self.output_base_dir / config.test_id
        test_dir.mkdir(parents=True, exist_ok=True)

        # 0. Automated World Join if configured
        if config.world_name and config.auto_join_world:
            status_check = self.client.get_status()
            if (
                not status_check.minecraft.in_game
                or status_check.minecraft.world_name != config.world_name
            ):
                logger.info(
                    f"[Pre-Flight] Automatically joining world: {config.world_name}"
                )
                self.client.join_world(
                    world_name=config.world_name, wait_for_ready=True
                )

        # 1. Pre-Flight Readiness Check
        baseline = self.client.get_status()
        logger.info(
            f"[Pre-Flight] Baseline captured: Minecraft {baseline.minecraft.version}, "
            f"Render Dist: {baseline.graphics.render_distance}, Shaders: {baseline.shaders.active}"
        )

        runs: list[RunResult] = []

        # 2. Execute Repetitions
        for rep in range(config.repetitions):
            logger.info(f"--- Running Repetition {rep + 1}/{config.repetitions} ---")
            run_result = self._execute_run(config, rep, test_dir)
            runs.append(run_result)

            if rep < config.repetitions - 1 and config.cooldown_seconds > 0:
                time.sleep(config.cooldown_seconds)

        # 3. Statistical Aggregation
        aggregated = self._aggregate_metrics(runs)

        # 4. Quality Assessment
        fps_cv = aggregated["average_fps"].cv_percent
        quality_assessment = "PASSED"
        quality_notes = []

        if fps_cv > 8.0:
            quality_assessment = "HIGH_VARIANCE"
            quality_notes.append(
                f"FPS Coefficient of Variation is high ({fps_cv:.1f}% > 8.0%). Background activity or thermal throttling suspected."
            )
        elif fps_cv > 4.0:
            quality_notes.append(
                f"FPS Coefficient of Variation ({fps_cv:.1f}%) indicates moderate run-to-run variation."
            )
        else:
            quality_notes.append(
                f"Excellent reproducibility: FPS CV is {fps_cv:.2f}% (<= 4.0%)."
            )

        # 5. Build Report
        report = BenchmarkReport(
            test_id=config.test_id,
            timestamp_epoch_ms=int(time.time() * 1000),
            config=config,
            baseline_environment=baseline.model_dump(),
            runs=runs,
            aggregated=aggregated,
            quality_assessment=quality_assessment,
            quality_notes=quality_notes,
        )

        # 6. Save JSON & HTML
        json_path = test_dir / f"benchmark_report_{config.test_id}.json"
        with open(json_path, "w", encoding="utf-8") as f:
            json.dump(report.model_dump(), f, indent=2)
        report.json_report_path = str(json_path)

        html_path = test_dir / f"benchmark_report_{config.test_id}.html"
        render_html_report(report, html_path)
        report.html_report_path = str(html_path)

        # 7. Optional World Leave
        if config.leave_world_after:
            logger.info(
                "[Post-Benchmark] Leaving world as configured in leave_world_after."
            )
            try:
                self.client.leave_world()
            except (BridgeClientError, RuntimeError) as e:
                logger.warning(f"Could not leave world after benchmark: {e}")

        logger.info(f"=== Benchmark Suite Finished: {config.test_id} ===")
        logger.info(f"Report generated: {html_path}")
        return report

    def _execute_run(
        self, config: BenchmarkConfig, run_index: int, test_dir: pathlib.Path
    ) -> RunResult:
        # A. Warmup Phase
        self.client.post_benchmark_action("START_WARMUP", config.test_id)
        time.sleep(config.warmup_seconds)

        # B. Start JFR if enabled
        jfr_active = False
        if config.enable_jfr:
            try:
                self.client.start_jfr(
                    name=f"{config.test_id}_run_{run_index + 1}", preset="default"
                )
                jfr_active = True
            except (BridgeClientError, RuntimeError) as e:
                logger.warning(
                    f"Could not start JFR recording for run {run_index + 1}: {e}"
                )

        # C. Measurement Phase
        self.client.post_benchmark_action("START_RECORDING", config.test_id)

        nvml = NvmlEngine()
        telemetry_samples: list[dict[str, Any]] = []

        start_mono = time.perf_counter_ns()
        target_mono = start_mono + int(config.measurement_seconds * 1_000_000_000)

        while time.perf_counter_ns() < target_mono:
            now_mono = time.perf_counter_ns()
            gpu = nvml.sample()
            cpu = SystemEngine.sample()

            telemetry_samples.append(
                {
                    "timestamp_epoch_ms": int(time.time() * 1000),
                    "timestamp_monotonic_ns": now_mono,
                    "elapsed_seconds": round((now_mono - start_mono) / 1e9, 4),
                    "gpu_utilization_percent": gpu.gpu_utilization_percent
                    if gpu
                    else 0,
                    "memory_used_mb": gpu.memory_used_mb if gpu else 0,
                    "core_clock_mhz": gpu.core_clock_mhz if gpu else 0,
                    "temperature_celsius": gpu.temperature_celsius if gpu else 0,
                    "power_watts": gpu.power_watts if gpu else 0.0,
                    "total_cpu_percent": cpu.total_cpu_percent,
                    "ram_used_mb": cpu.memory_used_mb,
                }
            )
            time.sleep(0.08)

        actual_duration = (time.perf_counter_ns() - start_mono) / 1e9
        nvml.close()

        # D. Stop Recording
        self.client.post_benchmark_action("STOP", config.test_id)

        # E. Stop JFR if active
        jfr_dump_file = None
        if jfr_active:
            try:
                jfr_res = self.client.stop_jfr()
                jfr_dump_file = jfr_res.get("dump_path")
            except (BridgeClientError, RuntimeError) as e:
                logger.warning(f"Could not stop JFR recording: {e}")

        # F. Fetch Frametimes
        frametimes_resp = self.client.get_frametimes(limit=10000)
        raw_ns = frametimes_resp.frametimes_ns
        total_frames = len(raw_ns)

        # E. Compute Statistical Metrics
        if total_frames > 0:
            times_ms = sorted([t / 1_000_000.0 for t in raw_ns])
            total_time_ms = sum(times_ms)
            avg_fps = (
                (total_frames / (total_time_ms / 1000.0)) if total_time_ms > 0 else 0.0
            )

            def percentile(sorted_vals: list[float], p: float) -> float:
                k = (len(sorted_vals) - 1) * p
                f = math.floor(k)
                c = math.ceil(k)
                if f == c:
                    return sorted_vals[int(k)]
                return sorted_vals[int(f)] * (c - k) + sorted_vals[int(c)] * (k - f)

            p50 = percentile(times_ms, 0.50)
            p90 = percentile(times_ms, 0.90)
            p95 = percentile(times_ms, 0.95)
            p99 = percentile(times_ms, 0.99)
            p99_9 = percentile(times_ms, 0.999)

            cutoff_1pct = max(1, int(total_frames * 0.01))
            slowest_1pct = times_ms[-cutoff_1pct:]
            low_1 = 1000.0 / (sum(slowest_1pct) / len(slowest_1pct))

            cutoff_01pct = max(1, int(total_frames * 0.001))
            slowest_01pct = times_ms[-cutoff_01pct:]
            low_01 = 1000.0 / (sum(slowest_01pct) / len(slowest_01pct))
        else:
            avg_fps = p50 = p90 = p95 = p99 = p99_9 = low_1 = low_01 = 0.0

        # Telemetry averages
        gpu_utils = [t["gpu_utilization_percent"] for t in telemetry_samples]
        avg_gpu = sum(gpu_utils) / len(gpu_utils) if gpu_utils else 0.0

        gpu_temps = [t["temperature_celsius"] for t in telemetry_samples]
        max_temp = max(gpu_temps) if gpu_temps else 0

        gpu_powers = [t["power_watts"] for t in telemetry_samples]
        avg_power = sum(gpu_powers) / len(gpu_powers) if gpu_powers else 0.0

        cpu_utils = [t["total_cpu_percent"] for t in telemetry_samples]
        avg_cpu = sum(cpu_utils) / len(cpu_utils) if cpu_utils else 0.0

        # F. Persist Run CSV Files
        csv_ft_path = test_dir / f"run_{run_index + 1}_frametimes.csv"
        with open(csv_ft_path, "w", newline="", encoding="utf-8") as f:
            writer = csv.writer(f)
            writer.writerow(
                ["frame_index", "duration_ns", "duration_ms", "instant_fps"]
            )
            for idx, dur_ns in enumerate(raw_ns):
                dur_ms = dur_ns / 1_000_000.0
                fps = (1000.0 / dur_ms) if dur_ms > 0 else 0.0
                writer.writerow([idx, dur_ns, round(dur_ms, 4), round(fps, 2)])

        csv_tel_path = test_dir / f"run_{run_index + 1}_telemetry.csv"
        if telemetry_samples:
            with open(csv_tel_path, "w", newline="", encoding="utf-8") as f:
                writer = csv.DictWriter(f, fieldnames=list(telemetry_samples[0].keys()))
                writer.writeheader()
                writer.writerows(telemetry_samples)

        return RunResult(
            run_index=run_index,
            duration_seconds=round(actual_duration, 3),
            total_frames=total_frames,
            average_fps=round(avg_fps, 2),
            p50_frametime_ms=round(p50, 3),
            p90_frametime_ms=round(p90, 3),
            p95_frametime_ms=round(p95, 3),
            p99_frametime_ms=round(p99, 3),
            p99_9_frametime_ms=round(p99_9, 3),
            low_1_percent_fps=round(low_1, 2),
            low_0_1_percent_fps=round(low_01, 2),
            avg_gpu_utilization_percent=round(avg_gpu, 1),
            max_gpu_temperature_celsius=max_temp,
            avg_gpu_power_watts=round(avg_power, 2),
            avg_cpu_percent=round(avg_cpu, 1),
            frametimes_csv_path=str(csv_ft_path),
            telemetry_csv_path=str(csv_tel_path) if telemetry_samples else None,
            jfr_dump_path=jfr_dump_file,
        )

    def _aggregate_metrics(self, runs: list[RunResult]) -> dict[str, AggregatedMetric]:
        """Compute mean, std dev, min, max, and CV% across all runs."""
        metrics_keys = [
            "average_fps",
            "low_1_percent_fps",
            "low_0_1_percent_fps",
            "p50_frametime_ms",
            "p90_frametime_ms",
            "p95_frametime_ms",
            "p99_frametime_ms",
            "p99_9_frametime_ms",
            "avg_gpu_utilization_percent",
            "avg_gpu_power_watts",
            "avg_cpu_percent",
        ]

        result: dict[str, AggregatedMetric] = {}
        r_count = len(runs)

        for key in metrics_keys:
            vals = [float(getattr(r, key)) for r in runs]
            mean = sum(vals) / r_count
            min_val = min(vals)
            max_val = max(vals)

            if r_count > 1:
                variance = sum((v - mean) ** 2 for v in vals) / (r_count - 1)
                std_dev = math.sqrt(variance)
            else:
                std_dev = 0.0

            cv = (std_dev / mean * 100.0) if mean > 0 else 0.0

            result[key] = AggregatedMetric(
                mean=round(mean, 2),
                std_dev=round(std_dev, 2),
                min=round(min_val, 2),
                max=round(max_val, 2),
                cv_percent=round(cv, 2),
            )

        return result
