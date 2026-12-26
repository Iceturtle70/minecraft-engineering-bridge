"""Comprehensive integration tests for Bridge 5.0 features."""

from __future__ import annotations

import pathlib
import socket
import subprocess
import time

import pytest

from bridge_companion import hotswap, lifecycle
from bridge_companion.client import BridgeClient


def _find_free_loopback_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.bind(("127.0.0.1", 0))
        return int(s.getsockname()[1])


def test_pipeline_atomic_and_auto_rollback(bridge_java_server):
    """Verify atomic multi-step /api/v1/pipeline/run with save_as, wait_for, and auto_rollback."""
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    client.set_player_health(20.0)

    res = client.run_pipeline(
        steps=[
            {"op": "command", "command": "time set day"},
            {"op": "interact_block", "x": 104, "y": 64, "z": -200, "sneak": True},
            {"op": "gui_open"},
            {"op": "gui_act", "selector": "text~=Recipe Book"},
            {"op": "wait_for", "condition": "ticks", "ticks": 1},
            {"op": "inspect_block", "x": 102, "y": 64, "z": -200, "save_as": "stairs_blk"},
            {"op": "assert", "target": "player.health", "expected_value": "20.0"},
        ],
        checkpoint_box={"min_x": 99, "min_y": 63, "min_z": -201, "max_x": 105, "max_y": 66, "max_z": -198},
        auto_rollback=True,
        compact=True,
    )

    assert res.status == "OK"
    assert res.success is True
    assert res.executed == 7
    assert res.succeeded == 7
    assert res.checkpoint_id is not None
    assert res.rollback is not None
    assert res.rollback.get("success") is True
    assert res.saved["stairs_blk"]["block_id"] == "minecraft:oak_stairs"
    client.close_gui()


def test_gui_act_and_delta_wire_mode(bridge_java_server):
    """Verify semantic screen_type, gui_act selectors, slot_deltas, non_empty, and since_rev."""
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    client.give_item("minecraft:diamond", count=4)
    client.open_gui()

    gui_compact = client.get_gui_state(
        non_empty=True,
        compact=True,
        fields=["has_active_screen", "screen_class", "screen_type", "rev", "slots", "widgets"],
    )
    assert gui_compact.has_active_screen is True
    assert gui_compact.rev is not None
    assert gui_compact.unchanged is False

    gui_unchanged = client.get_gui_state(
        non_empty=True,
        compact=True,
        fields=["has_active_screen", "screen_class", "screen_type", "rev", "slots", "widgets"],
        since_rev=gui_compact.rev,
    )
    assert gui_unchanged.unchanged is True
    assert gui_unchanged.rev == gui_compact.rev

    act_text = client.gui_act("text~=Recipe Book")
    assert act_text.success is True
    assert act_text.handled is True
    assert act_text.matched_kind == "widget"

    act_idx = client.gui_act("widget:index=0")
    assert act_idx.success is True
    assert act_idx.handled is True

    gui_full = client.get_gui_state()
    filled = [s for s in gui_full.slots if s.item.count > 0 and s.item.item_id != "minecraft:air"]
    assert len(filled) > 0
    target_item = filled[0].item.item_id
    act_slot = client.gui_act(f"slot:item={target_item}", shift=True)
    assert act_slot.success is True
    assert act_slot.matched_kind == "slot"
    assert len(act_slot.slot_deltas) >= 1

    inv_compact = client.get_player_inventory(non_empty=True, compact=True)
    assert inv_compact.rev is not None
    inv_unchanged = client.get_player_inventory(non_empty=True, compact=True, since_rev=inv_compact.rev)
    assert inv_unchanged.unchanged is True

    state_compact = client.get_player_state(non_empty=True, compact=True, fields=["player"])
    assert state_compact.player is not None
    assert state_compact.world is None
    assert state_compact.rev is not None
    state_unchanged = client.get_player_state(
        non_empty=True,
        compact=True,
        fields=["player"],
        since_rev=state_compact.rev,
    )
    assert state_unchanged.unchanged is True

    cont = client.inspect_container(109, 64, -200, side="up", non_empty=True, compact=True)
    assert cont.storage_source == "FABRIC_TRANSFER_API"
    client.close_gui()


def test_world_checkpoint_and_rollback(bridge_java_server):
    """Verify /api/v1/world/checkpoint, /checkpoints, and /rollback restore player and region."""
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    client.set_player_health(20.0)

    cp = client.create_checkpoint(99, 63, -201, 101, 65, -199, checkpoint_id="cp_unit_test", include_player=True)
    assert cp.success is True
    assert cp.checkpoint_id == "cp_unit_test"
    assert cp.block_count == 27

    cps = client.list_checkpoints()
    assert any(c.checkpoint_id == "cp_unit_test" for c in cps)

    client.set_player_health(6.0)
    st_low = client.get_player_state()
    assert st_low.player is not None and st_low.player.health == 6.0

    rb = client.rollback_checkpoint("cp_unit_test")
    assert rb.success is True
    assert rb.restored_blocks == 27
    assert rb.restored_player is True
    st_restored = client.get_player_state()
    assert st_restored.player is not None and st_restored.player.health == 20.0


def test_tick_control_time_machine(bridge_java_server):
    """Verify /api/v1/testing/tick across STATUS, FREEZE, STEP, SPRINT, RATE, and UNFREEZE."""
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    st0 = client.control_ticks("STATUS")
    assert st0.success is True
    base_time = st0.world_time

    fr = client.control_ticks("FREEZE")
    assert fr.frozen is True

    step = client.control_ticks("STEP", ticks=10)
    assert step.ticks_advanced == 10
    assert step.world_time == base_time + 10

    sp = client.control_ticks("SPRINT", ticks=25, wait=True)
    assert sp.ticks_advanced == 25
    assert sp.world_time == base_time + 35

    rt = client.control_ticks("RATE", rate=40.0)
    assert rt.tick_rate == pytest.approx(40.0)

    unfr = client.control_ticks("UNFREEZE")
    assert unfr.frozen is False


def test_mixins_and_live_errors_endpoints(bridge_java_server):
    """Verify /api/v1/diagnostics/mixins and /api/v1/diagnostics/errors."""
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    mx = client.inspect_mixins("HandledScreen")
    assert mx.count >= 1
    assert any("HandledScreenAccessor" in m.mixin_class for m in mx.mixins)

    mx_all = client.inspect_mixins("*")
    assert mx_all.count >= 4

    errs = client.get_live_errors(since_id=0, limit=25)
    assert errs.count == len(errs.errors)


def test_set_of_mark_screenshot_response(bridge_java_server):
    """Verify Set-of-Mark GUI screenshot parameters and cropped/annotated metadata."""
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    client.open_gui()
    shot = client.capture_screenshot(
        filename_prefix="test_som",
        crop="gui",
        crop_margin=24,
        annotate=True,
        grid=True,
    )
    assert shot.success is True
    assert shot.cropped is True
    assert shot.annotated is True
    assert isinstance(shot.legend, dict)
    if shot.path:
        pathlib.Path(shot.path).unlink(missing_ok=True)
    client.close_gui()


def test_warm_standby_tick_evaluation(tmp_path: pathlib.Path, monkeypatch: pytest.MonkeyPatch):
    """Verify warm-standby watchdog decision states (KEEP_ALIVE, STOP_IDLE, STOP_PRODUCTIVE_CONFLICT, EXIT_MISSING)."""
    inst_dir = tmp_path / "1.21.1-engineering-test"
    cfg_dir = inst_dir / "minecraft" / "config"
    cfg_dir.mkdir(parents=True)
    (cfg_dir / ".bridge_warm_state.json").write_text('{"pid": 1234, "last_activity": 100.0}', encoding="utf-8")

    monkeypatch.setattr(lifecycle, "is_test_instance_running", lambda: None)
    assert lifecycle.evaluate_warm_standby_tick(1234, 600, test_instance_path=inst_dir, now=200.0) == "EXIT_MISSING"

    monkeypatch.setattr(lifecycle, "is_test_instance_running", lambda: 1234)
    monkeypatch.setattr(lifecycle, "is_productive_instance_active", lambda: (True, 9999))
    assert (
        lifecycle.evaluate_warm_standby_tick(1234, 600, test_instance_path=inst_dir, now=200.0)
        == "STOP_PRODUCTIVE_CONFLICT"
    )

    monkeypatch.setattr(lifecycle, "is_productive_instance_active", lambda: (False, None))
    assert lifecycle.evaluate_warm_standby_tick(1234, 600, test_instance_path=inst_dir, now=250.0) == "KEEP_ALIVE"
    assert lifecycle.evaluate_warm_standby_tick(1234, 600, test_instance_path=inst_dir, now=750.0) == "STOP_IDLE"


def test_configure_test_jdwp_backup_and_security(tmp_path: pathlib.Path, monkeypatch: pytest.MonkeyPatch):
    """Verify JDWP instance.cfg updates create .bak backups, strip cleanly, and enforce testbed quarantine."""
    inst_dir = tmp_path / "1.21.1-engineering-test"
    inst_dir.mkdir()
    cfg = inst_dir / "instance.cfg"
    orig_text = 'name=Test\nJvmArgs="-Xmx4096M -XX:+UseG1GC"\nFullscreen=false\n'
    cfg.write_text(orig_text, encoding="utf-8")

    monkeypatch.setattr(lifecycle, "is_test_instance_running", lambda: None)

    res_on = lifecycle.configure_test_jdwp(enable=True, port=5055, test_instance_path=inst_dir)
    assert res_on["jdwp_enabled"] is True
    bak = inst_dir / "instance.cfg.bak"
    assert bak.exists()
    assert bak.read_text(encoding="utf-8") == orig_text

    updated_on = cfg.read_text(encoding="utf-8")
    assert "-Xmx4096M -XX:+UseG1GC" in updated_on
    assert "-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:5055" in updated_on

    # Idempotent re-enable should not duplicate agentlib argument
    lifecycle.configure_test_jdwp(enable=True, port=5055, test_instance_path=inst_dir)
    assert cfg.read_text(encoding="utf-8").count("-agentlib:jdwp=") == 1

    res_off = lifecycle.configure_test_jdwp(enable=False, port=5055, test_instance_path=inst_dir)
    assert res_off["jdwp_enabled"] is False
    updated_off = cfg.read_text(encoding="utf-8")
    assert "-agentlib:jdwp=" not in updated_off
    assert "-Xmx4096M -XX:+UseG1GC" in updated_off

    prod_dir = tmp_path / "1.21.1"
    prod_dir.mkdir()
    with pytest.raises(lifecycle.LifecycleSecurityError):
        lifecycle.configure_test_jdwp(enable=True, port=5055, test_instance_path=prod_dir)


def test_hotswap_rejects_non_loopback_host(tmp_path: pathlib.Path):
    """Verify non-loopback JDWP targets are blocked immediately."""
    dummy = tmp_path / "Dummy.class"
    dummy.write_bytes(b"\xca\xfe\xba\xbe")
    with pytest.raises(ValueError, match="loopback"):
        hotswap.hotswap_classes({"Dummy": dummy}, port=5005, host="192.168.1.10")


def test_live_jdk21_loopback_jdwp_hotswap(tmp_path: pathlib.Path):
    """Spin up a live JDK 21 JVM with loopback JDWP and HotSwap class bytecode without restarting."""
    java_exe = pathlib.Path(hotswap._find_jdk21_java_exe())
    javac_exe = java_exe.with_name("javac.exe" if java_exe.name.endswith(".exe") else "javac")
    if not java_exe.exists() or not javac_exe.exists():
        pytest.skip("JDK 21 javac/java not available for live JDWP HotSwap test")

    src = tmp_path / "HotTarget.java"
    src.write_text(
        "public class HotTarget {\n"
        "    public static int value() { return 1; }\n"
        "    public static void main(String[] args) throws Exception {\n"
        "        for (int i = 0; i < 300; i++) {\n"
        "            System.out.println(\"VAL=\" + value());\n"
        "            System.out.flush();\n"
        "            Thread.sleep(40);\n"
        "        }\n"
        "    }\n"
        "}\n",
        encoding="utf-8",
    )
    subprocess.run([str(javac_exe), str(src)], check=True, timeout=20)

    port = _find_free_loopback_port()
    proc = subprocess.Popen(
        [
            str(java_exe),
            f"-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:{port}",
            "-cp",
            str(tmp_path),
            "HotTarget",
        ],
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
    )
    try:
        assert proc.stdout is not None
        seen_v1 = False
        deadline = time.monotonic() + 10.0
        while time.monotonic() < deadline:
            line = proc.stdout.readline().strip()
            if line == "VAL=1":
                seen_v1 = True
                break
        assert seen_v1, "Target JVM did not emit VAL=1 before HotSwap"

        src.write_text(
            "public class HotTarget {\n"
            "    public static int value() { return 2; }\n"
            "    public static void main(String[] args) throws Exception {\n"
            "        for (int i = 0; i < 300; i++) {\n"
            "            System.out.println(\"VAL=\" + value());\n"
            "            System.out.flush();\n"
            "            Thread.sleep(40);\n"
            "        }\n"
            "    }\n"
            "}\n",
            encoding="utf-8",
        )
        subprocess.run([str(javac_exe), str(src)], check=True, timeout=20)

        swap_res = hotswap.hotswap_classes({"HotTarget": tmp_path / "HotTarget.class"}, port=port)
        assert swap_res["success"] is True, f"HotSwap failed: {swap_res}"
        assert "HotTarget" in swap_res["redefined_classes"]

        seen_v2 = False
        deadline2 = time.monotonic() + 10.0
        while time.monotonic() < deadline2:
            line = proc.stdout.readline().strip()
            if line == "VAL=2":
                seen_v2 = True
                break
        assert seen_v2, "Target JVM did not flip output to VAL=2 after JDWP HotSwap"
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()
            proc.wait(timeout=3)
