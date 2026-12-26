"""Comprehensive offline/headless unit and integration tests for Bridge 5.1 Live Creative Studio."""

from __future__ import annotations

import asyncio
import json
import pathlib
import zipfile
from unittest.mock import patch

import pytest

from bridge_companion import lifecycle, mcp_server, studio
from bridge_companion.client import BridgeClient


def test_studio_http_endpoints_via_client_and_mcp(bridge_java_server, tmp_path: pathlib.Path):
    """Verify all 6 /api/v1/studio/* endpoints through BridgeClient and mc_studio Router MCP."""
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    st = client.get_studio_shader_status()
    assert st.iris_installed is True
    assert "Studio_Dev_Shader" in st.available_packs

    rel_ok = client.reload_studio_shader(
        pack_name="Studio_Dev_Shader",
        enabled=True,
        options={"SHADOW_RES": "2048", "BLOOM": "true"},
    )
    assert rel_ok.success is True
    assert rel_ok.using_iris_pipeline is True
    assert rel_ok.fallback_to_vanilla is False

    rel_bad = client.reload_studio_shader(pack_name="broken_dev_shader", enabled=True)
    assert rel_bad.success is False
    assert rel_bad.fallback_to_vanilla is True
    assert len(rel_bad.parsed_errors) >= 1
    assert rel_bad.parsed_errors[0].line == 42

    before_png = tmp_path / "before.png"
    after_png = tmp_path / "after.png"
    studio.write_rgba_png(before_png, 16, 16, (20, 20, 20, 255))
    studio.write_rgba_png(after_png, 16, 16, (220, 220, 220, 255))
    diff = client.diff_studio_images(str(before_png), str(after_png), write_diff_image=True)
    assert diff.success is True
    assert diff.width == 16 and diff.height == 16
    assert diff.changed_pixels_percent == pytest.approx(100.0)
    assert diff.after_mean_luma > diff.before_mean_luma
    assert diff.diff_image_path and pathlib.Path(diff.diff_image_path).exists()

    with patch("bridge_companion.mcp_server._get_client", return_value=client):
        res_schema = asyncio.run(mcp_server.server.call_tool("mc_schema", {"domain": "studio"}))
        assert not res_schema.is_error
        assert "scaffold" in json.loads(res_schema.content[0].text)["actions"]

        res_packs = asyncio.run(mcp_server.server.call_tool("mc_studio", {"action": "packs_list"}))
        assert not res_packs.is_error
        assert len(json.loads(res_packs.content[0].text)["resource_packs"]) >= 2

        res_rp = asyncio.run(
            mcp_server.server.call_tool(
                "mc_studio",
                {"action": "resourcepack_reload", "params": {"enable": ["file/Studio_Test_RP"]}},
            )
        )
        assert not res_rp.is_error
        assert "file/Studio_Test_RP" in json.loads(res_rp.content[0].text)["enabled_packs"]

        res_dp = asyncio.run(
            mcp_server.server.call_tool(
                "mc_studio",
                {"action": "datapack_reload", "params": {"enable": ["file/studio_test_dp"]}},
            )
        )
        assert not res_dp.is_error
        assert "file/studio_test_dp" in json.loads(res_dp.content[0].text)["enabled_packs"]


def test_studio_security_barriers(tmp_path: pathlib.Path):
    """Verify workspace allowlist rejects path traversal, Bridge repo writes, and productive instances."""
    with pytest.raises(studio.StudioSecurityError):
        studio.resolve_studio_path(studio.BRIDGE_REPO_ROOT / "bridge-mod")

    prod_path = lifecycle.PROD_INSTANCE_DIR / "minecraft" / "mods"
    with pytest.raises(studio.StudioSecurityError):
        studio.resolve_studio_path(prod_path, allowed_roots=(tmp_path, lifecycle.PROD_INSTANCE_DIR))

    with pytest.raises(studio.StudioSecurityError):
        studio.assert_test_instance_dir(tmp_path / "1.21.1")

    outside = tmp_path / "outside"
    outside.mkdir()
    allowed = tmp_path / "studio_ws"
    allowed.mkdir()
    with pytest.raises(studio.StudioSecurityError):
        studio.resolve_studio_path(outside, allowed_roots=(allowed,))


def test_studio_scaffold_sync_and_cleanup(bridge_java_server, tmp_path: pathlib.Path, monkeypatch: pytest.MonkeyPatch):
    """Verify shader/resourcepack/datapack scaffolding, JSON validation, sync, and cleanup in isolated tmp testbed."""
    ws = tmp_path / "studio_ws"
    ws.mkdir()
    test_inst = tmp_path / "1.21.1-engineering-test"
    (test_inst / "minecraft" / "mods").mkdir(parents=True)
    monkeypatch.setattr(lifecycle, "is_test_instance_running", lambda: None)

    sh = studio.scaffold_project("shader", "dev_glow", workspace_root=ws, allowed_roots=(ws,))
    rp = studio.scaffold_project("resourcepack", "dev_tex", workspace_root=ws, allowed_roots=(ws,))
    dp = studio.scaffold_project("datapack", "dev_rules", workspace_root=ws, allowed_roots=(ws,))

    assert (ws / "dev_glow" / "shaders" / "gbuffers_terrain.fsh").is_file()
    sample_png = ws / "dev_tex" / "assets" / "dev_tex" / "textures" / "block" / "studio_sample.png"
    assert sample_png.read_bytes().startswith(b"\x89PNG\r\n\x1a\n")
    assert (ws / "dev_rules" / "data" / "dev_rules" / "recipe" / "studio_diamond_to_emerald.json").is_file()
    assert studio.validate_pack_json_files(ws / "dev_tex") == []

    # Invalid JSON fails pre-validation cleanly before calling MC reload
    bad_json = ws / "dev_tex" / "broken.json"
    bad_json.write_text("{invalid json", encoding="utf-8")
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    bad_res = studio.sync_and_reload_resourcepack(
        client, ws / "dev_tex", test_instance_path=test_inst, allowed_roots=(ws,)
    )
    assert bad_res["status"] == "FAILED" and bad_res["phase"] == "PRE_VALIDATE"
    bad_json.unlink()

    sh_res = studio.sync_and_reload_shader(client, sh["project_dir"], test_instance_path=test_inst, allowed_roots=(ws,))
    assert sh_res["status"] == "OK"
    assert (test_inst / "minecraft" / "shaderpacks" / "dev_glow" / "shaders" / "final.fsh").is_file()

    rp_res = studio.sync_and_reload_resourcepack(client, rp["project_dir"], test_instance_path=test_inst, allowed_roots=(ws,))
    assert rp_res["status"] == "OK"
    assert (test_inst / "minecraft" / "resourcepacks" / "dev_tex" / "pack.mcmeta").is_file()

    dp_res = studio.sync_and_reload_datapack(client, dp["project_dir"], test_instance_path=test_inst, allowed_roots=(ws,))
    assert dp_res["status"] == "OK"
    assert (test_inst / "minecraft" / "saves" / lifecycle.TEST_WORLD_NAME / "datapacks" / "dev_rules" / "pack.mcmeta").is_file()

    ab = studio.run_shader_ab_test(
        client,
        project_dir=sh["project_dir"],
        test_instance_path=test_inst,
        allowed_roots=(ws,),
    )
    assert ab["status"] == "OK"
    for key in ("before_screenshot", "after_screenshot"):
        if ab.get(key):
            pathlib.Path(ab[key]).unlink(missing_ok=True)
    if ab.get("image_diff") and ab["image_diff"].get("diff_image_path"):
        pathlib.Path(ab["image_diff"]["diff_image_path"]).unlink(missing_ok=True)

    clean = studio.studio_cleanup(test_instance_path=test_inst)
    assert clean["removed"]["shaderpacks"] == ["dev_glow"]
    assert clean["removed"]["resourcepacks"] == ["dev_tex"]
    assert clean["removed"]["datapacks"] == ["dev_rules"]


def test_gradle_error_parser_and_dev_cycle_productive_guard(tmp_path: pathlib.Path, monkeypatch: pytest.MonkeyPatch):
    """Verify javac error extraction, HotSwap class diff cache, runClient helper, and productive-instance guard."""
    errs = studio.parse_gradle_javac_errors(
        r"D:\ws\src\Main.java:42: error: cannot find symbol",
        r"D:\ws\src\Main.java:10: warning: unchecked call",
    )
    assert len(errs) == 2
    assert errs[0]["line"] == 42 and errs[0]["severity"] == "ERROR"

    ws = tmp_path / "mods_ws"
    ws.mkdir()
    mod = studio.scaffold_project("mod", "probe_mod", workspace_root=ws, allowed_roots=(ws,))
    proj_dir = pathlib.Path(mod["project_dir"])

    # Prepare non-destructive runClient init script
    rc = studio.prepare_runclient_dev_bridge(proj_dir, jdwp_port=5056, allowed_roots=(ws,))
    init_text = pathlib.Path(rc["init_script"]).read_text(encoding="utf-8")
    assert "address=127.0.0.1:5056" in init_text
    assert "minecraft-bridge-mod-5.1.0.jar" in init_text

    # Fake a named compileJava output class and verify incremental diff + structural fallback detection
    classes_dir = proj_dir / "build" / "classes" / "java" / "main" / "dev" / "studio" / "probe_mod"
    classes_dir.mkdir(parents=True)
    cls_file = classes_dir / "ProbeModMod.class"
    cls_file.write_bytes(b"\xca\xfe\xba\xbev1")

    seen_calls: list[dict[str, pathlib.Path]] = []

    def _mock_build_ok(pdir, task="remapJar", allowed_roots=None):
        return {"success": True, "task": task, "jar_path": None}

    def _fake_swap_ok(mappings, port):
        seen_calls.append(mappings)
        return {"success": True, "redefined_classes": list(mappings.keys()), "missing_classes": []}

    monkeypatch.setattr(studio, "build_mod_project", _mock_build_ok)

    hs1 = studio.hotswap_mod_project(
        proj_dir, jdwp_port=5005, mapping_mode="named", allowed_roots=(ws,), swap_fn=_fake_swap_ok
    )
    assert hs1["success"] is True and hs1["changed_count"] == 1
    assert "dev.studio.probe_mod.ProbeModMod" in seen_calls[0]

    hs2 = studio.hotswap_mod_project(
        proj_dir, jdwp_port=5005, mapping_mode="named", allowed_roots=(ws,), swap_fn=_fake_swap_ok
    )
    assert hs2["success"] is True and hs2["changed_count"] == 0

    cls_file.write_bytes(b"\xca\xfe\xba\xbev2")

    def _fake_swap_structural(mappings, port):
        return {"success": False, "error": "UnsupportedOperationException: schema change", "missing_classes": []}

    hs3 = studio.hotswap_mod_project(
        proj_dir, jdwp_port=5005, mapping_mode="named", allowed_roots=(ws,), swap_fn=_fake_swap_structural
    )
    assert hs3["success"] is False and hs3["requires_restart"] is True
    assert hs3["reason"] == "STRUCTURAL_RESTART_REQUIRED"

    # Simulate valid JAR so run_mod_dev_cycle passes build gate then hits productive-instance safety block
    fake_jar = proj_dir / "build" / "libs" / "probe_mod-0.1.0.jar"
    fake_jar.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(fake_jar, "w") as zf:
        zf.writestr("dev/studio/probe_mod/ProbeModMod.class", b"\xca\xfe\xba\xbe")

    monkeypatch.setattr(
        studio,
        "build_mod_project",
        lambda pdir, task="remapJar", allowed_roots=None: {"success": True, "jar_path": str(fake_jar)},
    )
    monkeypatch.setattr(lifecycle, "is_productive_instance_active", lambda: (True, 9999))
    with pytest.raises(lifecycle.LifecycleSecurityError):
        studio.run_mod_dev_cycle(proj_dir, allowed_roots=(ws,))


def test_real_scaffolded_fabric_mod_gradle_remapjar(tmp_path: pathlib.Path, monkeypatch: pytest.MonkeyPatch):
    """Scaffold a genuine Fabric 1.21.1 mod and compile + remapJar it via Gradle (never starts Minecraft)."""
    ws = tmp_path / "real_mod_ws"
    ws.mkdir()
    mod_info = studio.scaffold_project("mod", "studio_probe", workspace_root=ws, allowed_roots=(ws,))
    proj_dir = pathlib.Path(mod_info["project_dir"])

    res = studio.build_mod_project(
        proj_dir, task="remapJar", timeout_seconds=180.0, no_daemon=True, allowed_roots=(ws,)
    )
    assert res["success"] is True, f"Scaffolded mod remapJar failed: {res}"
    jar_path = pathlib.Path(res["jar_path"])
    assert jar_path.is_file()

    # Deploy & uninstall cleanly in a mocked isolated testbed folder (never touching real testbed or MC)
    test_inst = tmp_path / "1.21.1-engineering-test"
    (test_inst / "minecraft" / "mods").mkdir(parents=True)
    monkeypatch.setattr(lifecycle, "is_test_instance_running", lambda: None)

    dep = studio.deploy_dev_mod(proj_dir, jar_path=jar_path, test_instance_path=test_inst, allowed_roots=(ws,))
    assert pathlib.Path(dep["deployed_path"]).is_file()
    uninst = studio.uninstall_dev_mod(dep["mod_key"], test_instance_path=test_inst)
    assert uninst["removed"] is True
    assert not pathlib.Path(dep["deployed_path"]).exists()
