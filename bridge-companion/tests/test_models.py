"""Unit tests for Bridge data models."""

from bridge_companion.models import (
    FrametimesResponse,
    HealthResponse,
    StatusResponse,
    VerificationStatus,
)


def test_health_response_parsing():
    raw_json = """{
        "status": "UP",
        "bridge_version": "1.0.0",
        "minecraft_version": "1.21.1",
        "jvm_uptime_ms": 42000
    }"""
    model = HealthResponse.model_validate_json(raw_json)
    assert model.status == "UP"
    assert model.bridge_version == "1.0.0"
    assert model.minecraft_version == "1.21.1"
    assert model.jvm_uptime_ms == 42000


def test_status_response_parsing():
    raw_json = """{
        "timestamp_epoch_ms": 1740000000000,
        "minecraft": {
            "version": "1.21.1",
            "loader": "Fabric 0.19.5",
            "in_game": true,
            "world_name": "benchmark_world",
            "dimension": "minecraft:overworld",
            "is_paused": false,
            "current_screen": null,
            "status": "VERIFIED"
        },
        "jvm": {
            "java_version": "21.0.12",
            "vendor": "Amazon.com Inc.",
            "heap_used_mb": 1024,
            "heap_total_mb": 2048,
            "heap_max_mb": 4096,
            "gc_count": 5,
            "gc_time_ms": 50,
            "status": "VERIFIED"
        },
        "graphics": {
            "render_distance": 12,
            "simulation_distance": 12,
            "vsync": false,
            "max_fps": 190,
            "graphics_mode": "FANCY",
            "status": "VERIFIED"
        },
        "shaders": {
            "installed": true,
            "active": false,
            "current_pack": null,
            "status": "VERIFIED"
        },
        "voxy": {
            "installed": true,
            "active": true,
            "lod_distance": 8.25,
            "status": "VERIFIED"
        },
        "bridge_connection": {
            "client_port": 28888,
            "active_benchmark": false,
            "status": "VERIFIED"
        }
    }"""
    model = StatusResponse.model_validate_json(raw_json)
    assert model.minecraft.version == "1.21.1"
    assert model.minecraft.loader == "Fabric 0.19.5"
    assert model.minecraft.in_game is True
    assert model.jvm.java_version == "21.0.12"
    assert model.graphics.max_fps == 190
    assert model.voxy.lod_distance == 8.25
    assert model.minecraft.status == VerificationStatus.VERIFIED


def test_frametimes_parsing():
    raw_json = """{
        "count": 3,
        "dropped_frames": 0,
        "frametimes_ns": [6800000, 6900000, 7000000],
        "status": "VERIFIED"
    }"""
    model = FrametimesResponse.model_validate_json(raw_json)
    assert model.count == 3
    assert len(model.frametimes_ns) == 3
    assert model.frametimes_ns[1] == 6900000
