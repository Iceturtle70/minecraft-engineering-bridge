"""End-to-End integration test between Python Companion Client and Java Bridge HTTP Server."""

import pytest

from bridge_companion.client import BridgeAuthenticationError, BridgeClient
from bridge_companion.session import TelemetrySession


def test_e2e_health_check(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"])
    health = client.get_health()
    assert health.status == "UP"
    assert health.bridge_version == "5.1.0"
    assert "1.21.1" in health.minecraft_version
    assert health.jvm_uptime_ms >= 0


def test_e2e_keep_alive_context_manager(bridge_java_server):
    with BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    ) as client:
        h1 = client.get_health()
        http_inst_1 = client._http_client
        h2 = client.get_health()
        http_inst_2 = client._http_client
        assert h1.bridge_version == "5.1.0"
        assert h2.bridge_version == "5.1.0"
        assert http_inst_1 is not None
        assert http_inst_1 is http_inst_2
        assert http_inst_1.is_closed is False
    assert client._http_client is None


def test_e2e_status_unauthorized_without_token(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token="invalid-token")
    with pytest.raises(BridgeAuthenticationError):
        client.get_status()


def test_e2e_status_with_valid_token(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    status = client.get_status()
    assert status.minecraft.status.value == "VERIFIED"
    assert "1.21.1" in status.minecraft.version
    assert status.minecraft.window_width > 0
    assert status.jvm.java_version.startswith("21.")
    assert status.jvm.heap_max_mb > 0
    assert status.bridge_connection.client_port == bridge_java_server["port"]
    assert status.bridge_connection.active_benchmark is False


def test_e2e_mods_listing(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    mods_resp = client.get_mods()
    assert mods_resp.status.value == "VERIFIED"
    assert mods_resp.total > 0
    mod_ids = [m.id for m in mods_resp.mods]
    assert "minecraft" in mod_ids
    assert "sodium" in mod_ids
    assert "iris" in mod_ids
    assert "voxy" in mod_ids


def test_e2e_mods_filtering(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    mods_resp = client.get_mods(query="sodium")
    assert mods_resp.status.value == "VERIFIED"
    assert mods_resp.total == 1
    assert mods_resp.mods[0].id == "sodium"


def test_e2e_frametimes_telemetry(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    ft = client.get_frametimes(limit=10)
    assert ft.status.value == "VERIFIED"
    assert ft.count == 3
    assert len(ft.frametimes_ns) == 3
    assert 6900000 in ft.frametimes_ns


def test_e2e_telemetry_session_recording(bridge_java_server, tmp_path):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    session = TelemetrySession(
        client=client, output_dir=tmp_path, sample_interval_seconds=0.05
    )

    summary = session.record(duration_seconds=0.5)

    assert summary.duration_seconds >= 0.4
    assert summary.total_frames == 3
    assert summary.average_fps > 0.0
    assert summary.low_1_percent_fps > 0.0
    assert summary.p50_frametime_ms > 0.0

    # Verify structured files created
    json_files = list(tmp_path.glob("*_metadata.json"))
    assert len(json_files) == 1

    csv_telemetry_files = list(tmp_path.glob("*_telemetry.csv"))
    assert len(csv_telemetry_files) == 1

    csv_frametimes_files = list(tmp_path.glob("*_frametimes.csv"))
    assert len(csv_frametimes_files) == 1

    # Check frametimes CSV contents
    content = csv_frametimes_files[0].read_text()
    assert "frame_index,duration_ns,duration_ms,instant_fps" in content
    assert "6900000" in content
