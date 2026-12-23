"""Tests for Profiler Integration (Java Flight Recorder) and Diagnostics."""

import pathlib

from bridge_companion.benchmark_engine import BenchmarkEngine
from bridge_companion.benchmark_models import BenchmarkConfig
from bridge_companion.client import BridgeClient


def test_jfr_lifecycle(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    # 1. Start JFR
    start_res = client.start_jfr(name="py-test-session", preset="default")
    assert start_res["success"] is True
    assert start_res["status"] == "RUNNING"
    assert start_res["recording_name"] == "py-test-session"

    # 2. Check JFR Status
    status_res = client.get_jfr_status()
    assert status_res["is_recording"] is True
    assert status_res["recording_name"] == "py-test-session"

    # 3. Stop JFR
    stop_res = client.stop_jfr()
    assert stop_res["success"] is True
    assert stop_res["status"] == "STOPPED"
    assert stop_res["file_size_bytes"] > 0
    dump_path = pathlib.Path(stop_res["dump_path"])
    assert dump_path.exists()
    assert dump_path.suffix == ".jfr"


def test_thread_dump_diagnostics(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    threads = client.get_threads_diagnostics()
    assert threads["status"] == "VERIFIED"
    assert threads["total_threads"] > 0
    assert threads["deadlocked_count"] == 0
    assert len(threads["threads"]) > 0


def test_gc_diagnostics(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    gc = client.get_gc_diagnostics()
    assert gc["status"] == "VERIFIED"
    assert len(gc["gc_collectors"]) > 0
    assert len(gc["memory_pools"]) > 0


def test_spark_diagnostics(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    spark = client.get_spark_diagnostics()
    assert "status" in spark
    assert spark["status"] in ["VERIFIED", "UNAVAILABLE"]


def test_benchmark_with_jfr_profiling(bridge_java_server, tmp_path):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = BenchmarkEngine(client=client, output_base_dir=tmp_path)

    config = BenchmarkConfig(
        test_id="test-jfr-bench",
        warmup_seconds=0.5,
        measurement_seconds=1.0,
        repetitions=1,
        enable_jfr=True,
    )

    report = engine.run(config)
    assert len(report.runs) == 1
    run = report.runs[0]
    assert run.jfr_dump_path is not None
    jfr_file = pathlib.Path(run.jfr_dump_path)
    assert jfr_file.exists()
    assert jfr_file.stat().st_size > 0
