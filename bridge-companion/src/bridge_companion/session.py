"""Telemetry session manager and structured data persistence."""

from __future__ import annotations

import csv
import json
import logging
import math
import pathlib
import time
import uuid
from typing import Any

from pydantic import BaseModel

from bridge_companion.client import BridgeClient
from bridge_companion.models import StatusResponse
from bridge_companion.telemetry import NvmlEngine, SystemEngine

logger = logging.getLogger("TelemetrySession")


class SessionSummary(BaseModel):
    """Statistical summary of a telemetry recording session."""

    session_id: str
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


class TelemetrySession:
    """Orchestrates synchronized collection and persistence of in-game and hardware metrics."""

    def __init__(
        self,
        client: BridgeClient,
        output_dir: pathlib.Path,
        sample_interval_seconds: float = 0.1,
    ) -> None:
        self.client = client
        self.output_dir = output_dir
        self.sample_interval = sample_interval_seconds
        self.output_dir.mkdir(parents=True, exist_ok=True)

    def record(self, duration_seconds: float) -> SessionSummary:
        """Execute a recorded telemetry session for the specified duration."""
        session_id = f"session-{uuid.uuid4().hex[:8]}"
        logger.info(
            f"[Session {session_id}] Starting {duration_seconds}s recording session..."
        )

        # 1. Capture baseline game state
        baseline_status = self.client.get_status()

        # 2. Hardware telemetry collectors
        nvml = NvmlEngine()
        telemetry_samples: list[dict[str, Any]] = []

        start_time_monotonic = time.perf_counter_ns()
        end_time_monotonic = start_time_monotonic + int(
            duration_seconds * 1_000_000_000
        )

        # 3. Sampling loop
        while time.perf_counter_ns() < end_time_monotonic:
            now_mono = time.perf_counter_ns()
            now_epoch = int(time.time() * 1000)

            gpu = nvml.sample()
            cpu = SystemEngine.sample()

            telemetry_samples.append(
                {
                    "timestamp_epoch_ms": now_epoch,
                    "timestamp_monotonic_ns": now_mono,
                    "elapsed_seconds": round(
                        (now_mono - start_time_monotonic) / 1e9, 4
                    ),
                    "gpu_utilization_percent": gpu.gpu_utilization_percent
                    if gpu
                    else 0,
                    "memory_used_mb": gpu.memory_used_mb if gpu else 0,
                    "core_clock_mhz": gpu.core_clock_mhz if gpu else 0,
                    "memory_clock_mhz": gpu.memory_clock_mhz if gpu else 0,
                    "temperature_celsius": gpu.temperature_celsius if gpu else 0,
                    "power_watts": gpu.power_watts if gpu else 0.0,
                    "total_cpu_percent": cpu.total_cpu_percent,
                    "ram_used_mb": cpu.memory_used_mb,
                }
            )

            time.sleep(self.sample_interval)

        actual_duration = (time.perf_counter_ns() - start_time_monotonic) / 1e9
        nvml.close()

        # 4. Fetch recorded frametimes from Bridge Mod
        frametimes_resp = self.client.get_frametimes(limit=10000)
        raw_ns = frametimes_resp.frametimes_ns

        # 5. Calculate statistical metrics
        summary = self._compute_summary(
            session_id, actual_duration, raw_ns, telemetry_samples
        )

        # 6. Structured persistence
        self._persist_session(
            session_id, summary, baseline_status, telemetry_samples, raw_ns
        )

        logger.info(
            f"[Session {session_id}] Finished: Avg FPS: {summary.average_fps:.2f}, 1% Low: {summary.low_1_percent_fps:.2f}"
        )
        return summary

    def _compute_summary(
        self,
        session_id: str,
        duration: float,
        raw_frametimes_ns: list[int],
        telemetry: list[dict[str, Any]],
    ) -> SessionSummary:
        total_frames = len(raw_frametimes_ns)

        if total_frames > 0:
            times_ms = sorted([t / 1_000_000.0 for t in raw_frametimes_ns])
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

            # 1% Lows: Mean of slowest 1% of frames converted to FPS
            cutoff_1pct = max(1, int(total_frames * 0.01))
            slowest_1pct = times_ms[-cutoff_1pct:]
            low_1 = 1000.0 / (sum(slowest_1pct) / len(slowest_1pct))

            cutoff_01pct = max(1, int(total_frames * 0.001))
            slowest_01pct = times_ms[-cutoff_01pct:]
            low_01 = 1000.0 / (sum(slowest_01pct) / len(slowest_01pct))
        else:
            avg_fps = 0.0
            p50 = p90 = p95 = p99 = p99_9 = low_1 = low_01 = 0.0

        # Telemetry averages
        gpu_utils = [t["gpu_utilization_percent"] for t in telemetry]
        avg_gpu = sum(gpu_utils) / len(gpu_utils) if gpu_utils else 0.0

        gpu_temps = [t["temperature_celsius"] for t in telemetry]
        max_temp = max(gpu_temps) if gpu_temps else 0

        gpu_powers = [t["power_watts"] for t in telemetry]
        avg_power = sum(gpu_powers) / len(gpu_powers) if gpu_powers else 0.0

        cpu_utils = [t["total_cpu_percent"] for t in telemetry]
        avg_cpu = sum(cpu_utils) / len(cpu_utils) if cpu_utils else 0.0

        return SessionSummary(
            session_id=session_id,
            duration_seconds=round(duration, 3),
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
        )

    def _persist_session(
        self,
        session_id: str,
        summary: SessionSummary,
        baseline: StatusResponse,
        telemetry: list[dict[str, Any]],
        frametimes_ns: list[int],
    ) -> None:
        # A. session JSON metadata
        json_path = self.output_dir / f"{session_id}_metadata.json"
        metadata = {
            "summary": summary.model_dump(),
            "baseline_environment": baseline.model_dump(),
            "telemetry_samples_count": len(telemetry),
            "frametimes_count": len(frametimes_ns),
        }
        with open(json_path, "w", encoding="utf-8") as f:
            json.dump(metadata, f, indent=2)

        # B. Telemetry time-series CSV
        csv_telemetry_path = self.output_dir / f"{session_id}_telemetry.csv"
        if telemetry:
            with open(csv_telemetry_path, "w", newline="", encoding="utf-8") as f:
                writer = csv.DictWriter(f, fieldnames=list(telemetry[0].keys()))
                writer.writeheader()
                writer.writerows(telemetry)

        # C. Frametimes CSV
        csv_frametimes_path = self.output_dir / f"{session_id}_frametimes.csv"
        with open(csv_frametimes_path, "w", newline="", encoding="utf-8") as f:
            writer = csv.writer(f)
            writer.writerow(
                ["frame_index", "duration_ns", "duration_ms", "instant_fps"]
            )
            for idx, dur_ns in enumerate(frametimes_ns):
                dur_ms = dur_ns / 1_000_000.0
                fps = (1000.0 / dur_ms) if dur_ms > 0 else 0.0
                writer.writerow([idx, dur_ns, round(dur_ms, 4), round(fps, 2)])
