"""Tests for NVML and System Telemetry samplers."""

from bridge_companion.telemetry import NvmlEngine, SystemEngine


def test_system_engine_sampling():
    sample = SystemEngine.sample()
    assert sample.total_cpu_percent >= 0.0
    assert len(sample.per_core_percent) > 0
    assert sample.memory_total_mb > 1024
    assert sample.memory_used_mb > 0
    assert sample.status == "VERIFIED"


def test_nvml_engine_sampling():
    engine = NvmlEngine()
    if engine.initialized:
        sample = engine.sample()
        assert sample is not None
        assert "NVIDIA" in sample.device_name
        assert sample.core_clock_mhz > 0
        assert sample.memory_total_mb > 1024
        assert sample.temperature_celsius > 0
        assert sample.power_watts >= 0.0
        assert sample.status == "VERIFIED"
        engine.close()
    else:
        # Fallback if running in virtualized CI without GPU
        assert engine.device_name == "Unknown NVIDIA GPU"
