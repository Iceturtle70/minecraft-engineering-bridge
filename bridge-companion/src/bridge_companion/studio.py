"""Bridge 5.1 Live Creative Studio engine for Fabric 1.21.1 mods, Iris shaders, resource packs, and data packs."""

from __future__ import annotations

import hashlib
import json
import logging
import os
import pathlib
import re
import shutil
import socket
import struct
import subprocess
import time
import zipfile
import zlib
from collections.abc import Callable, Sequence
from typing import Any

from bridge_companion import lifecycle
from bridge_companion.client import BridgeClient
from bridge_companion.hotswap import hotswap_classes

logger = logging.getLogger("MinecraftBridgeStudio")

BRIDGE_REPO_ROOT = pathlib.Path(__file__).resolve().parents[3]
DEFAULT_STUDIO_ROOT = pathlib.Path(
    os.environ.get(
        "BRIDGE_STUDIO_ROOT",
        str(BRIDGE_REPO_ROOT.parent / "minecraft_studio_projects"),
    )
)
DEFAULT_ALLOWED_ROOTS = (DEFAULT_STUDIO_ROOT,)
_SLUG_RE = re.compile(r"^[a-zA-Z0-9_-]{2,48}$")
_MOD_ID_RE = re.compile(r"^[a-z][a-z0-9_]{1,31}$")
_JAVAC_ERR_RE = re.compile(r"^(?P<file>.+\.java):(?P<line>\d+):\s*(?P<sev>error|warning):\s*(?P<msg>.+)$")


class StudioSecurityError(PermissionError):
    """Raised when a Studio operation targets an unauthorized, productive, or Bridge-internal path."""


def _get_allowed_roots(allowed_roots: Sequence[str | pathlib.Path] | None = None) -> tuple[pathlib.Path, ...]:
    roots: list[pathlib.Path] = []
    if allowed_roots is not None:
        roots.extend(pathlib.Path(r).resolve() for r in allowed_roots)
    else:
        roots.extend(r.resolve() for r in DEFAULT_ALLOWED_ROOTS)
        extra = os.environ.get("BRIDGE_STUDIO_ROOTS", "").strip()
        if extra:
            for item in extra.split(os.pathsep):
                if item.strip():
                    roots.append(pathlib.Path(item.strip()).resolve())
    return tuple(roots)


def _is_relative_to(path: pathlib.Path, parent: pathlib.Path) -> bool:
    try:
        path.relative_to(parent)
        return True
    except ValueError:
        return False


def _assert_not_productive_or_bridge_repo(resolved: pathlib.Path) -> None:
    if _is_relative_to(resolved, BRIDGE_REPO_ROOT.resolve()):
        raise StudioSecurityError(
            f"Security Alert: Studio operations must never modify Bridge repository files ({resolved})."
        )
    prod_instance = lifecycle.PROD_INSTANCE_DIR.resolve()
    if _is_relative_to(resolved, prod_instance):
        raise StudioSecurityError(
            f"Security Alert: Studio operations cannot target productive instance ({resolved})."
        )


def resolve_studio_path(
    target: str | pathlib.Path,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> pathlib.Path:
    """Resolve and validate that target resides within an approved Studio workspace root."""
    if not str(target).strip():
        raise ValueError("Target path cannot be empty")
    raw = pathlib.Path(target)
    resolved = raw.resolve()
    _assert_not_productive_or_bridge_repo(resolved)

    roots = _get_allowed_roots(allowed_roots)
    if not any(_is_relative_to(resolved, r) for r in roots):
        allowed_desc = ", ".join(str(r) for r in roots)
        raise StudioSecurityError(
            f"Security Alert: Path '{resolved}' is outside allowed Studio workspaces ({allowed_desc})."
        )
    return resolved


def assert_test_instance_dir(test_instance_path: pathlib.Path) -> pathlib.Path:
    """Ensure mutating deployments strictly target the isolated 1.21.1-engineering-test directory."""
    resolved = pathlib.Path(test_instance_path).resolve()
    if "1.21.1-engineering-test" not in str(resolved).lower():
        raise StudioSecurityError(
            f"Security Alert: Deployments restricted to 1.21.1-engineering-test, got {resolved}"
        )
    return resolved


def _managed_registry_path(test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR) -> pathlib.Path:
    base = assert_test_instance_dir(test_instance_path)
    return base / "minecraft" / "config" / ".bridge_studio_managed.json"


def _load_managed_registry(test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR) -> dict[str, Any]:
    reg_path = _managed_registry_path(test_instance_path)
    empty: dict[str, Any] = {"shaderpacks": {}, "resourcepacks": {}, "datapacks": {}, "mods": {}}
    if not reg_path.exists():
        return empty
    try:
        data = json.loads(reg_path.read_text(encoding="utf-8"))
        for key in empty:
            if not isinstance(data.get(key), dict):
                data[key] = {}
        return data
    except (OSError, json.JSONDecodeError):
        return empty


def _save_managed_registry(
    data: dict[str, Any],
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
) -> None:
    reg_path = _managed_registry_path(test_instance_path)
    reg_path.parent.mkdir(parents=True, exist_ok=True)
    reg_path.write_text(json.dumps(data, indent=2), encoding="utf-8")


def _png_chunk(tag: bytes, payload: bytes) -> bytes:
    crc = zlib.crc32(tag + payload) & 0xFFFFFFFF
    return struct.pack(">I", len(payload)) + tag + payload + struct.pack(">I", crc)


def write_rgba_png(
    output_path: str | pathlib.Path,
    width: int,
    height: int,
    rgba: bytes | bytearray | tuple[int, int, int, int] = (255, 255, 255, 255),
) -> pathlib.Path:
    """Write a valid 8-bit RGBA PNG without external imaging libraries."""
    if width <= 0 or height <= 0:
        raise ValueError(f"PNG dimensions must be positive, got {width}x{height}")

    if isinstance(rgba, tuple):
        if len(rgba) != 4:
            raise ValueError("RGBA color tuple must have 4 elements")
        pixel = bytes(max(0, min(255, int(c))) for c in rgba)
        raw_pixels = pixel * (width * height)
    else:
        raw_pixels = bytes(rgba)
        if len(raw_pixels) != width * height * 4:
            raise ValueError(f"Expected {width * height * 4} RGBA bytes, got {len(raw_pixels)}")

    stride = width * 4
    scanlines = b"".join(b"\x00" + raw_pixels[y * stride : (y + 1) * stride] for y in range(height))
    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    png_bytes = (
        b"\x89PNG\r\n\x1a\n"
        + _png_chunk(b"IHDR", ihdr)
        + _png_chunk(b"IDAT", zlib.compress(scanlines, level=6))
        + _png_chunk(b"IEND", b"")
    )
    out = pathlib.Path(output_path)
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_bytes(png_bytes)
    return out


def validate_pack_json_files(directory: str | pathlib.Path) -> list[dict[str, str]]:
    """Parse all .json and .mcmeta files under a pack folder before triggering live MC reloads."""
    root = pathlib.Path(directory)
    errors: list[dict[str, str]] = []
    if not root.exists():
        return [{"file": str(root), "error": "Pack directory does not exist"}]

    for file_path in sorted(root.rglob("*")):
        if not file_path.is_file():
            continue
        if file_path.suffix.lower() not in (".json", ".mcmeta"):
            continue
        try:
            json.loads(file_path.read_text(encoding="utf-8"))
        except (OSError, UnicodeDecodeError, json.JSONDecodeError) as exc:
            errors.append({"file": str(file_path.relative_to(root)), "error": str(exc)})
    return errors


def _sha256_file(path: pathlib.Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as fh:
        for chunk in iter(lambda: fh.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def _is_jdk21(home: pathlib.Path) -> bool:
    javac_name = "javac.exe" if os.name == "nt" else "javac"
    if not (home / "bin" / javac_name).is_file():
        return False
    release_file = home / "release"
    if not release_file.is_file():
        return False
    try:
        release_text = release_file.read_text(encoding="utf-8", errors="ignore")
    except OSError:
        return False
    return 'JAVA_VERSION="21.' in release_text


def _find_jdk21_home() -> str | None:
    env_home = os.environ.get("JAVA_HOME")
    if env_home and _is_jdk21(pathlib.Path(env_home)):
        return env_home
    for base, pattern in (
        (pathlib.Path(r"C:\Program Files\Amazon Corretto"), "jdk21*"),
        (pathlib.Path(r"C:\Program Files\Eclipse Adoptium"), "jdk-21*"),
    ):
        if base.exists():
            for entry in sorted(base.glob(pattern), reverse=True):
                if _is_jdk21(entry):
                    return str(entry)
    return None


def scaffold_project(
    kind: str,
    name: str,
    workspace_root: str | pathlib.Path | None = None,
    mod_id: str | None = None,
    author: str = "StudioAgent",
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Generate a ready-to-build Fabric 1.21.1 mod, Iris shaderpack, resourcepack, or datapack template."""
    norm_kind = kind.strip().lower()
    if norm_kind not in ("shader", "resourcepack", "datapack", "mod"):
        raise ValueError(f"Unsupported scaffold kind: {kind!r} (expected shader|resourcepack|datapack|mod)")
    if not _SLUG_RE.match(name):
        raise ValueError(f"Invalid project name {name!r}; use 2..48 chars [a-zA-Z0-9_-]")

    base_root = pathlib.Path(workspace_root) if workspace_root else DEFAULT_STUDIO_ROOT
    resolved_root = resolve_studio_path(base_root, allowed_roots=allowed_roots)
    project_dir = resolve_studio_path(resolved_root / name, allowed_roots=allowed_roots)
    if project_dir.exists() and any(project_dir.iterdir()):
        raise FileExistsError(f"Project directory already exists and is not empty: {project_dir}")
    project_dir.mkdir(parents=True, exist_ok=True)

    ns = (mod_id or re.sub(r"[^a-z0-9_]", "_", name.lower())).strip("_")
    if not ns or not ns[0].isalpha():
        ns = "studio_" + (ns or "pack")
    ns = ns[:32]
    if not _MOD_ID_RE.match(ns):
        raise ValueError(f"Invalid namespace/mod_id derived: {ns!r}")

    created: list[str] = []
    if norm_kind == "shader":
        shaders_dir = project_dir / "shaders"
        shaders_dir.mkdir(parents=True, exist_ok=True)
        files = {
            shaders_dir / "shaders.properties": (
                "# Bridge Studio Iris Shaderpack\n"
                "profile.LOW=BLOOM=false SHADOW_RES=512\n"
                "profile.HIGH=BLOOM=true SHADOW_RES=2048\n"
            ),
            shaders_dir / "gbuffers_terrain.vsh": (
                "#version 330 compatibility\n"
                "out vec2 texcoord;\n"
                "out vec4 glcolor;\n"
                "void main() {\n"
                "    gl_Position = ftransform();\n"
                "    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;\n"
                "    glcolor = gl_Color;\n"
                "}\n"
            ),
            shaders_dir / "gbuffers_terrain.fsh": (
                "#version 330 compatibility\n"
                "uniform sampler2D gtexture;\n"
                "in vec2 texcoord;\n"
                "in vec4 glcolor;\n"
                "/* DRAWBUFFERS:0 */\n"
                "layout(location = 0) out vec4 color;\n"
                "void main() {\n"
                "    vec4 tex = texture(gtexture, texcoord) * glcolor;\n"
                "    if (tex.a < 0.1) discard;\n"
                "    color = tex;\n"
                "}\n"
            ),
            shaders_dir / "composite.vsh": (
                "#version 330 compatibility\n"
                "out vec2 texcoord;\n"
                "void main() {\n"
                "    gl_Position = ftransform();\n"
                "    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;\n"
                "}\n"
            ),
            shaders_dir / "composite.fsh": (
                "#version 330 compatibility\n"
                "uniform sampler2D colortex0;\n"
                "in vec2 texcoord;\n"
                "/* DRAWBUFFERS:0 */\n"
                "layout(location = 0) out vec4 color;\n"
                "void main() {\n"
                "    color = texture(colortex0, texcoord);\n"
                "}\n"
            ),
            shaders_dir / "final.vsh": (
                "#version 330 compatibility\n"
                "out vec2 texcoord;\n"
                "void main() {\n"
                "    gl_Position = ftransform();\n"
                "    texcoord = (gl_TextureMatrix[0] * gl_MultiTexCoord0).xy;\n"
                "}\n"
            ),
            shaders_dir / "final.fsh": (
                "#version 330 compatibility\n"
                "uniform sampler2D colortex0;\n"
                "in vec2 texcoord;\n"
                "layout(location = 0) out vec4 color;\n"
                "void main() {\n"
                "    color = texture(colortex0, texcoord);\n"
                "}\n"
            ),
        }
        for p, text in files.items():
            p.write_text(text, encoding="utf-8")
            created.append(str(p.relative_to(project_dir)))

    elif norm_kind == "resourcepack":
        (project_dir / "pack.mcmeta").write_text(
            json.dumps(
                {
                    "pack": {
                        "pack_format": 34,
                        "description": f"{name} - Bridge 1.21.1 Studio Resource Pack",
                    }
                },
                indent=2,
            ),
            encoding="utf-8",
        )
        created.append("pack.mcmeta")
        tex_path = project_dir / "assets" / ns / "textures" / "block" / "studio_sample.png"
        write_rgba_png(tex_path, 16, 16, (48, 176, 224, 255))
        created.append(str(tex_path.relative_to(project_dir)))

        model_path = project_dir / "assets" / ns / "models" / "block" / "studio_sample.json"
        model_path.parent.mkdir(parents=True, exist_ok=True)
        model_path.write_text(
            json.dumps(
                {
                    "parent": "minecraft:block/cube_all",
                    "textures": {"all": f"{ns}:block/studio_sample"},
                },
                indent=2,
            ),
            encoding="utf-8",
        )
        created.append(str(model_path.relative_to(project_dir)))

        bs_path = project_dir / "assets" / ns / "blockstates" / "studio_sample.json"
        bs_path.parent.mkdir(parents=True, exist_ok=True)
        bs_path.write_text(
            json.dumps({"variants": {"": {"model": f"{ns}:block/studio_sample"}}}, indent=2),
            encoding="utf-8",
        )
        created.append(str(bs_path.relative_to(project_dir)))

    elif norm_kind == "datapack":
        (project_dir / "pack.mcmeta").write_text(
            json.dumps(
                {
                    "pack": {
                        "pack_format": 48,
                        "description": f"{name} - Bridge 1.21.1 Studio Data Pack",
                    }
                },
                indent=2,
            ),
            encoding="utf-8",
        )
        created.append("pack.mcmeta")

        recipe_path = project_dir / "data" / ns / "recipe" / "studio_diamond_to_emerald.json"
        recipe_path.parent.mkdir(parents=True, exist_ok=True)
        recipe_path.write_text(
            json.dumps(
                {
                    "type": "minecraft:crafting_shapeless",
                    "category": "misc",
                    "ingredients": [{"item": "minecraft:diamond"}],
                    "result": {"id": "minecraft:emerald", "count": 1},
                },
                indent=2,
            ),
            encoding="utf-8",
        )
        created.append(str(recipe_path.relative_to(project_dir)))

        tag_path = project_dir / "data" / ns / "tags" / "item" / "studio_gems.json"
        tag_path.parent.mkdir(parents=True, exist_ok=True)
        tag_path.write_text(
            json.dumps({"replace": False, "values": ["minecraft:diamond", "minecraft:emerald"]}, indent=2),
            encoding="utf-8",
        )
        created.append(str(tag_path.relative_to(project_dir)))

        fn_path = project_dir / "data" / ns / "function" / "studio_ping.mcfunction"
        fn_path.parent.mkdir(parents=True, exist_ok=True)
        fn_path.write_text(f"say [{ns}] datapack active\n", encoding="utf-8")
        created.append(str(fn_path.relative_to(project_dir)))

    else:  # norm_kind == "mod"
        created.extend(_write_fabric_mod_scaffold(project_dir, name, ns, author))

    return {
        "status": "OK",
        "kind": norm_kind,
        "name": name,
        "namespace": ns,
        "project_dir": str(project_dir),
        "files_created": created,
    }


def _to_pascal_case(value: str) -> str:
    parts = [p for p in re.split(r"[^a-zA-Z0-9]+", value) if p]
    return "".join(p[:1].upper() + p[1:] for p in parts) or "StudioMod"


def _write_fabric_mod_scaffold(
    project_dir: pathlib.Path,
    name: str,
    mod_id: str,
    author: str,
) -> list[str]:
    created: list[str] = []
    class_prefix = _to_pascal_case(mod_id)
    pkg = f"dev.studio.{mod_id}"
    pkg_rel = pathlib.Path(*pkg.split("."))

    bridge_mod_dir = BRIDGE_REPO_ROOT / "bridge-mod"
    for item in ("gradlew", "gradlew.bat"):
        src = bridge_mod_dir / item
        if src.exists():
            shutil.copy2(src, project_dir / item)
            created.append(item)
    wrapper_src = bridge_mod_dir / "gradle" / "wrapper"
    if wrapper_src.exists():
        wrapper_dst = project_dir / "gradle" / "wrapper"
        wrapper_dst.mkdir(parents=True, exist_ok=True)
        for wf in wrapper_src.iterdir():
            if wf.is_file():
                shutil.copy2(wf, wrapper_dst / wf.name)
                created.append(f"gradle/wrapper/{wf.name}")

    (project_dir / "settings.gradle").write_text(
        "pluginManagement {\n"
        "    repositories {\n"
        "        maven {\n"
        "            name = 'Fabric'\n"
        "            url = 'https://maven.fabricmc.net/'\n"
        "        }\n"
        "        mavenCentral()\n"
        "        gradlePluginPortal()\n"
        "    }\n"
        "}\n\n"
        f"rootProject.name = '{mod_id}'\n",
        encoding="utf-8",
    )
    created.append("settings.gradle")

    (project_dir / "gradle.properties").write_text(
        "org.gradle.jvmargs=-Xmx2G\n"
        "minecraft_version=1.21.1\n"
        "yarn_mappings=1.21.1+build.3\n"
        "loader_version=0.16.10\n"
        "mod_version=0.1.0\n"
        f"maven_group=dev.studio.{mod_id}\n"
        f"archives_base_name={mod_id}\n"
        "fabric_version=0.116.17+1.21.1\n",
        encoding="utf-8",
    )
    created.append("gradle.properties")

    (project_dir / "build.gradle").write_text(
        "plugins {\n"
        "    id 'fabric-loom' version '1.8-SNAPSHOT'\n"
        "    id 'maven-publish'\n"
        "}\n\n"
        "version = project.mod_version\n"
        "group = project.maven_group\n\n"
        "base {\n"
        "    archivesName = project.archives_base_name\n"
        "}\n\n"
        "dependencies {\n"
        "    minecraft \"com.mojang:minecraft:${project.minecraft_version}\"\n"
        "    mappings \"net.fabricmc:yarn:${project.yarn_mappings}:v2\"\n"
        "    modImplementation \"net.fabricmc:fabric-loader:${project.loader_version}\"\n"
        "    modImplementation \"net.fabricmc.fabric-api:fabric-api:${project.fabric_version}\"\n"
        "}\n\n"
        "processResources {\n"
        "    inputs.property \"version\", project.version\n"
        "    inputs.property \"minecraft_version\", project.minecraft_version\n"
        "    inputs.property \"loader_version\", project.loader_version\n"
        "    filesMatching(\"fabric.mod.json\") {\n"
        "        expand \"version\": project.version,\n"
        "                \"minecraft_version\": project.minecraft_version,\n"
        "                \"loader_version\": project.loader_version\n"
        "    }\n"
        "}\n\n"
        "tasks.withType(JavaCompile).configureEach {\n"
        "    it.options.release = 21\n"
        "}\n\n"
        "java {\n"
        "    toolchain {\n"
        "        languageVersion = JavaLanguageVersion.of(21)\n"
        "    }\n"
        "    sourceCompatibility = JavaVersion.VERSION_21\n"
        "    targetCompatibility = JavaVersion.VERSION_21\n"
        "}\n",
        encoding="utf-8",
    )
    created.append("build.gradle")

    res_dir = project_dir / "src" / "main" / "resources"
    res_dir.mkdir(parents=True, exist_ok=True)
    mod_cls = f"{pkg}.{class_prefix}Mod"
    mixin_file = f"{mod_id}.mixins.json"

    (res_dir / "fabric.mod.json").write_text(
        json.dumps(
            {
                "schemaVersion": 1,
                "id": mod_id,
                "version": "${version}",
                "name": name,
                "description": f"Fabric 1.21.1 Studio Mod ({name})",
                "authors": [author],
                "license": "MIT",
                "environment": "*",
                "entrypoints": {"main": [mod_cls]},
                "mixins": [mixin_file],
                "depends": {
                    "fabricloader": ">=0.16.0",
                    "minecraft": "~1.21.1",
                    "java": ">=21",
                    "fabric-api": "*",
                },
            },
            indent=2,
        ),
        encoding="utf-8",
    )
    created.append("src/main/resources/fabric.mod.json")

    (res_dir / mixin_file).write_text(
        json.dumps(
            {
                "required": True,
                "package": f"{pkg}.mixin",
                "compatibilityLevel": "JAVA_21",
                "mixins": [],
                "injectors": {"defaultRequire": 1},
            },
            indent=2,
        ),
        encoding="utf-8",
    )
    created.append(f"src/main/resources/{mixin_file}")

    java_dir = project_dir / "src" / "main" / "java" / pkg_rel
    (java_dir / "mixin").mkdir(parents=True, exist_ok=True)
    mod_java = java_dir / f"{class_prefix}Mod.java"
    mod_java.write_text(
        f"package {pkg};\n\n"
        "import net.fabricmc.api.ModInitializer;\n"
        "import org.slf4j.Logger;\n"
        "import org.slf4j.LoggerFactory;\n\n"
        f"public class {class_prefix}Mod implements ModInitializer {{\n"
        f"    public static final String MOD_ID = \"{mod_id}\";\n"
        "    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);\n\n"
        "    @Override\n"
        "    public void onInitialize() {\n"
        f"        LOGGER.info(\"Initialized studio mod {{}}\", MOD_ID);\n"
        "    }\n"
        "}\n",
        encoding="utf-8",
    )
    created.append(str(mod_java.relative_to(project_dir)))
    return created


def _sync_directory(src_dir: pathlib.Path, dst_dir: pathlib.Path) -> int:
    if dst_dir.exists():
        shutil.rmtree(dst_dir)
    shutil.copytree(src_dir, dst_dir)
    return sum(1 for p in dst_dir.rglob("*") if p.is_file())


def sync_and_reload_shader(
    client: BridgeClient,
    project_dir: str | pathlib.Path,
    pack_name: str | None = None,
    options: dict[str, str] | None = None,
    reset_options: bool = False,
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Sync an unpacked shaderpack folder into the isolated testbed shaderpacks/ dir and live-reload Iris."""
    src = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    if not (src / "shaders").is_dir():
        raise FileNotFoundError(f"Shader directory missing 'shaders/' subfolder: {src}")

    inst = assert_test_instance_dir(test_instance_path)
    target_name = (pack_name or src.name).strip()
    if not _SLUG_RE.match(target_name):
        raise ValueError(f"Invalid shaderpack name: {target_name!r}")

    dst = inst / "minecraft" / "shaderpacks" / target_name
    copied = _sync_directory(src, dst)

    reg = _load_managed_registry(inst)
    reg["shaderpacks"][target_name] = {"source": str(src), "synced_at": time.time()}
    _save_managed_registry(reg, inst)

    reload_res = client.reload_studio_shader(
        pack_name=target_name,
        enabled=True,
        options=options,
        reset_options=reset_options,
    )
    return {
        "status": "OK" if reload_res.success else "FAILED",
        "pack_name": target_name,
        "files_synced": copied,
        "reload": reload_res.model_dump(),
    }


def run_shader_ab_test(
    client: BridgeClient,
    project_dir: str | pathlib.Path | None = None,
    pack_name: str | None = None,
    options_after: dict[str, str] | None = None,
    camera_pos: tuple[float, float, float] | None = None,
    look_target: tuple[float, float, float] | None = None,
    time_of_day: str = "day",
    weather: str = "clear",
    write_diff_image: bool = True,
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Capture Before/After screenshots & FPS metrics around a shader edit/reload and analyze visual diff."""
    setup_cmds = [f"time set {time_of_day}", f"weather {weather}"]
    if camera_pos is not None:
        setup_cmds.append(f"tp @s {camera_pos[0]} {camera_pos[1]} {camera_pos[2]}")
    client.execute_commands_batch(setup_cmds)
    if look_target is not None:
        client.look_at(*look_target)
    time.sleep(0.25)

    shot_before = client.capture_screenshot(filename_prefix="studio_ab_before", crop="full")
    ft_before = client.get_frametimes(limit=60)
    fps_before = _calc_mean_fps(ft_before.frametimes_ns)

    reload_info: dict[str, Any]
    if project_dir is not None:
        reload_info = sync_and_reload_shader(
            client,
            project_dir=project_dir,
            pack_name=pack_name,
            options=options_after,
            test_instance_path=test_instance_path,
            allowed_roots=allowed_roots,
        )
    else:
        rel = client.reload_studio_shader(pack_name=pack_name, enabled=True, options=options_after)
        reload_info = {"status": "OK" if rel.success else "FAILED", "reload": rel.model_dump()}

    time.sleep(0.35)
    shot_after = client.capture_screenshot(filename_prefix="studio_ab_after", crop="full")
    ft_after = client.get_frametimes(limit=60)
    fps_after = _calc_mean_fps(ft_after.frametimes_ns)

    diff_dump: dict[str, Any] | None = None
    if (
        shot_before.path
        and shot_after.path
        and pathlib.Path(shot_before.path).is_file()
        and pathlib.Path(shot_after.path).is_file()
    ):
        diff_res = client.diff_studio_images(
            before_path=shot_before.path,
            after_path=shot_after.path,
            write_diff_image=write_diff_image,
        )
        diff_dump = diff_res.model_dump()

    return {
        "status": reload_info["status"],
        "before_screenshot": shot_before.path,
        "after_screenshot": shot_after.path,
        "mean_fps_before": fps_before,
        "mean_fps_after": fps_after,
        "fps_delta": round(fps_after - fps_before, 2) if fps_before > 0 and fps_after > 0 else 0.0,
        "reload": reload_info,
        "image_diff": diff_dump,
    }


def _calc_mean_fps(frametimes_ns: Sequence[int]) -> float:
    valid = [ns for ns in frametimes_ns if ns > 0]
    if not valid:
        return 0.0
    mean_ns = sum(valid) / len(valid)
    return round(1_000_000_000.0 / mean_ns, 2)


def sync_and_reload_resourcepack(
    client: BridgeClient,
    project_dir: str | pathlib.Path,
    pack_name: str | None = None,
    enable: bool = True,
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Pre-validate JSON/mcmeta, sync resource pack into isolated testbed, and reload Minecraft resources."""
    src = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    if not (src / "pack.mcmeta").is_file():
        raise FileNotFoundError(f"Resource pack missing pack.mcmeta: {src}")

    json_errors = validate_pack_json_files(src)
    if json_errors:
        return {"status": "FAILED", "phase": "PRE_VALIDATE", "json_errors": json_errors}

    inst = assert_test_instance_dir(test_instance_path)
    target_name = (pack_name or src.name).strip()
    if not _SLUG_RE.match(target_name):
        raise ValueError(f"Invalid resource pack name: {target_name!r}")

    dst = inst / "minecraft" / "resourcepacks" / target_name
    copied = _sync_directory(src, dst)

    reg = _load_managed_registry(inst)
    reg["resourcepacks"][target_name] = {"source": str(src), "synced_at": time.time()}
    _save_managed_registry(reg, inst)

    apply_res = client.apply_studio_resourcepacks(
        enable=[f"file/{target_name}"] if enable else [],
        disable=[] if enable else [f"file/{target_name}"],
        reload=True,
    )
    return {
        "status": "OK" if apply_res.success else "FAILED",
        "pack_name": target_name,
        "files_synced": copied,
        "reload": apply_res.model_dump(),
    }


def sync_and_reload_datapack(
    client: BridgeClient,
    project_dir: str | pathlib.Path,
    pack_name: str | None = None,
    world_name: str = lifecycle.TEST_WORLD_NAME,
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Pre-validate JSON/mcmeta, sync data pack into test world saves/<world>/datapacks, and reload server."""
    src = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    if not (src / "pack.mcmeta").is_file():
        raise FileNotFoundError(f"Data pack missing pack.mcmeta: {src}")

    json_errors = validate_pack_json_files(src)
    if json_errors:
        return {"status": "FAILED", "phase": "PRE_VALIDATE", "json_errors": json_errors}

    inst = assert_test_instance_dir(test_instance_path)
    target_name = (pack_name or src.name).strip()
    if not _SLUG_RE.match(target_name):
        raise ValueError(f"Invalid datapack name: {target_name!r}")

    # Prefer server-reported datapack directory when available and inside testbed
    packs_info = client.list_studio_packs()
    dp_root: pathlib.Path | None = None
    if packs_info.data_pack_dir:
        cand = pathlib.Path(packs_info.data_pack_dir).resolve()
        if _is_relative_to(cand, inst):
            dp_root = cand
    if dp_root is None:
        dp_root = inst / "minecraft" / "saves" / world_name / "datapacks"
    dp_root.mkdir(parents=True, exist_ok=True)

    dst = dp_root / target_name
    copied = _sync_directory(src, dst)

    reg = _load_managed_registry(inst)
    reg["datapacks"][target_name] = {
        "source": str(src),
        "world_path": str(dst),
        "synced_at": time.time(),
    }
    _save_managed_registry(reg, inst)

    reload_res = client.reload_studio_datapacks(enable=[f"file/{target_name}"])
    return {
        "status": "OK" if reload_res.success else "FAILED",
        "pack_name": target_name,
        "files_synced": copied,
        "reload": reload_res.model_dump(),
    }


def parse_gradle_javac_errors(*outputs: str) -> list[dict[str, Any]]:
    """Extract structured Java compiler file/line/message diagnostics from Gradle build logs."""
    errors: list[dict[str, Any]] = []
    seen: set[tuple[str, int, str]] = set()
    for text in outputs:
        if not text:
            continue
        for raw_line in text.splitlines():
            m = _JAVAC_ERR_RE.match(raw_line.strip())
            if m:
                file_path = m.group("file").strip()
                line_no = int(m.group("line"))
                sev = m.group("sev").upper()
                msg = m.group("msg").strip()
                key = (file_path, line_no, msg)
                if key not in seen:
                    seen.add(key)
                    errors.append({"file": file_path, "line": line_no, "severity": sev, "message": msg})
    return errors


def _find_built_mod_jar(project_dir: pathlib.Path) -> pathlib.Path | None:
    libs_dir = project_dir / "build" / "libs"
    if not libs_dir.is_dir():
        return None
    candidates = [
        p for p in libs_dir.glob("*.jar")
        if not p.name.endswith("-sources.jar") and not p.name.endswith("-dev.jar")
    ]
    if not candidates:
        return None
    return max(candidates, key=lambda p: p.stat().st_mtime)


def build_mod_project(
    project_dir: str | pathlib.Path,
    task: str = "remapJar",
    timeout_seconds: float = 240.0,
    no_daemon: bool = False,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Compile and package a Fabric 1.21.1 mod project using its Gradle wrapper and JDK 21."""
    proj = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    gradlew = proj / ("gradlew.bat" if os.name == "nt" else "gradlew")
    if not gradlew.is_file():
        raise FileNotFoundError(f"Gradle wrapper not found in mod project: {gradlew}")

    env = os.environ.copy()
    cmd = [str(gradlew), task, "--console=plain"]
    if no_daemon:
        cmd.append("--no-daemon")
    jdk21 = _find_jdk21_home()
    if jdk21:
        env["JAVA_HOME"] = jdk21
        jdk_bin = str(pathlib.Path(jdk21) / "bin")
        env["PATH"] = f"{jdk_bin}{os.pathsep}{env.get('PATH', '')}"
        cmd.append(f"-Dorg.gradle.java.home={jdk21}")

    t0 = time.monotonic()
    proc = subprocess.run(
        cmd,
        cwd=str(proj),
        env=env,
        capture_output=True,
        text=True,
        timeout=timeout_seconds,
        check=False,
    )
    elapsed_ms = int((time.monotonic() - t0) * 1000)
    javac_errors = parse_gradle_javac_errors(proc.stdout, proc.stderr)
    jar_path = _find_built_mod_jar(proj)

    return {
        "status": "OK" if proc.returncode == 0 else "FAILED",
        "success": proc.returncode == 0,
        "task": task,
        "duration_ms": elapsed_ms,
        "jar_path": str(jar_path) if jar_path and proc.returncode == 0 else None,
        "sha256": _sha256_file(jar_path) if jar_path and proc.returncode == 0 else None,
        "compiler_errors": javac_errors,
        "output_tail": (proc.stderr or proc.stdout or "")[-2000:],
    }


def _collect_class_hashes_from_jar(jar_path: pathlib.Path) -> dict[str, tuple[str, bytes]]:
    out: dict[str, tuple[str, bytes]] = {}
    with zipfile.ZipFile(jar_path, "r") as zf:
        for info in zf.infolist():
            if info.is_dir() or not info.filename.endswith(".class") or info.filename.endswith("module-info.class"):
                continue
            data = zf.read(info.filename)
            fqcn = info.filename[: -len(".class")].replace("/", ".")
            out[fqcn] = (hashlib.sha256(data).hexdigest(), data)
    return out


def _collect_class_hashes_from_dir(classes_dir: pathlib.Path) -> dict[str, tuple[str, bytes]]:
    out: dict[str, tuple[str, bytes]] = {}
    if not classes_dir.is_dir():
        return out
    for cls_file in classes_dir.rglob("*.class"):
        if cls_file.name == "module-info.class":
            continue
        rel = cls_file.relative_to(classes_dir).as_posix()
        data = cls_file.read_bytes()
        fqcn = rel[: -len(".class")].replace("/", ".")
        out[fqcn] = (hashlib.sha256(data).hexdigest(), data)
    return out


def hotswap_mod_project(
    project_dir: str | pathlib.Path,
    jdwp_port: int = 5005,
    mapping_mode: str = "remap",
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
    swap_fn: Callable[[dict[str, pathlib.Path], int], dict[str, Any]] | None = None,
) -> dict[str, Any]:
    """Incrementally build mod classes (remapped or named), diff vs cache, and HotSwap over loopback JDWP."""
    proj = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    mode = mapping_mode.strip().lower()
    if mode not in ("remap", "named"):
        raise ValueError(f"Unsupported mapping_mode: {mapping_mode!r}")

    task = "remapJar" if mode == "remap" else "compileJava"
    build_res = build_mod_project(proj, task=task, allowed_roots=allowed_roots)
    if not build_res["success"]:
        return {
            "status": "FAILED",
            "success": False,
            "phase": "BUILD",
            "requires_restart": False,
            "build": build_res,
        }

    if mode == "remap":
        jar_str = build_res.get("jar_path")
        if not jar_str:
            return {"status": "FAILED", "success": False, "error": "Built remapped JAR not found"}
        current = _collect_class_hashes_from_jar(pathlib.Path(jar_str))
    else:
        current = _collect_class_hashes_from_dir(proj / "build" / "classes" / "java" / "main")

    cache_file = proj / ".bridge_hotswap_cache.json"
    previous: dict[str, str] = {}
    if cache_file.exists():
        try:
            loaded = json.loads(cache_file.read_text(encoding="utf-8"))
            if isinstance(loaded, dict):
                previous = {str(k): str(v) for k, v in loaded.items()}
        except (OSError, json.JSONDecodeError):
            previous = {}

    changed: dict[str, bytes] = {
        fqcn: data
        for fqcn, (digest, data) in current.items()
        if previous.get(fqcn) != digest
    }
    if not changed:
        cache_file.write_text(
            json.dumps({k: v[0] for k, v in current.items()}, indent=2),
            encoding="utf-8",
        )
        return {
            "status": "OK",
            "success": True,
            "changed_count": 0,
            "requires_restart": False,
            "message": "No class bytecode changes detected since last HotSwap/build.",
        }

    tmp_dir = proj / ".bridge_hotswap_tmp"
    shutil.rmtree(tmp_dir, ignore_errors=True)
    tmp_dir.mkdir(parents=True, exist_ok=True)
    mappings: dict[str, pathlib.Path] = {}
    try:
        for fqcn, bytecode in changed.items():
            target_cls = tmp_dir / (fqcn.replace(".", "/") + ".class")
            target_cls.parent.mkdir(parents=True, exist_ok=True)
            target_cls.write_bytes(bytecode)
            mappings[fqcn] = target_cls

        swap_callable = swap_fn or (lambda mp, pt: hotswap_classes(mp, port=pt))
        swap_res = swap_callable(mappings, jdwp_port)
    finally:
        shutil.rmtree(tmp_dir, ignore_errors=True)

    missing = swap_res.get("missing_classes") or []
    err_msg = str(swap_res.get("error") or "")
    structural = bool(missing) or any(
        tok in err_msg for tok in ("UnsupportedOperationException", "SchemaChange", "HierarchyChange", "AddMethod", "DeleteMethod")
    )
    if swap_res.get("success"):
        cache_file.write_text(
            json.dumps({k: v[0] for k, v in current.items()}, indent=2),
            encoding="utf-8",
        )

    return {
        "status": "OK" if swap_res.get("success") else "FAILED",
        "success": bool(swap_res.get("success")),
        "changed_count": len(changed),
        "changed_classes": sorted(changed.keys()),
        "requires_restart": structural,
        "reason": "STRUCTURAL_RESTART_REQUIRED" if structural else None,
        "hotswap": swap_res,
    }


def seed_hotswap_cache(
    project_dir: str | pathlib.Path,
    jar_path: str | pathlib.Path | None = None,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> pathlib.Path:
    """Record current class hashes from built JAR so subsequent HotSwaps only transmit edited classes."""
    proj = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    target_jar = pathlib.Path(jar_path) if jar_path else _find_built_mod_jar(proj)
    if target_jar is None or not target_jar.exists():
        raise FileNotFoundError(f"Cannot seed HotSwap cache; no JAR found in {proj}")
    hashes = {k: v[0] for k, v in _collect_class_hashes_from_jar(target_jar).items()}
    cache_file = proj / ".bridge_hotswap_cache.json"
    cache_file.write_text(json.dumps(hashes, indent=2), encoding="utf-8")
    return cache_file


def deploy_dev_mod(
    project_dir: str | pathlib.Path,
    jar_path: str | pathlib.Path | None = None,
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Deploy a built dev mod JAR into 1.21.1-engineering-test/minecraft/mods and track it for cleanup."""
    proj = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    inst = assert_test_instance_dir(test_instance_path)
    running_pid = lifecycle.is_test_instance_running()
    if running_pid is not None:
        raise RuntimeError(f"Cannot deploy dev mod while test instance is running (PID {running_pid}).")

    src_jar = resolve_studio_path(jar_path, allowed_roots=(proj,)) if jar_path else _find_built_mod_jar(proj)
    if src_jar is None or not src_jar.is_file():
        raise FileNotFoundError(f"Built dev mod JAR not found in {proj / 'build' / 'libs'}")

    mods_dir = inst / "minecraft" / "mods"
    mods_dir.mkdir(parents=True, exist_ok=True)
    mod_key = proj.name

    reg = _load_managed_registry(inst)
    prev = reg["mods"].get(mod_key)
    if isinstance(prev, dict) and prev.get("filename"):
        old_path = mods_dir / str(prev["filename"])
        if old_path.exists() and "minecraft-bridge-mod" not in old_path.name:
            old_path.unlink()

    dst_jar = mods_dir / src_jar.name
    shutil.copy2(src_jar, dst_jar)
    sha = _sha256_file(dst_jar)
    seed_hotswap_cache(proj, dst_jar, allowed_roots=allowed_roots)

    reg["mods"][mod_key] = {
        "filename": dst_jar.name,
        "sha256": sha,
        "source_project": str(proj),
        "deployed_at": time.time(),
    }
    _save_managed_registry(reg, inst)
    return {
        "status": "OK",
        "mod_key": mod_key,
        "jar_name": dst_jar.name,
        "deployed_path": str(dst_jar),
        "sha256": sha,
    }


def uninstall_dev_mod(
    mod_key: str,
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
) -> dict[str, Any]:
    """Remove a Studio-managed dev mod JAR cleanly from 1.21.1-engineering-test/minecraft/mods."""
    inst = assert_test_instance_dir(test_instance_path)
    running_pid = lifecycle.is_test_instance_running()
    if running_pid is not None:
        raise RuntimeError(f"Cannot uninstall dev mod while test instance is running (PID {running_pid}).")

    reg = _load_managed_registry(inst)
    entry = reg["mods"].pop(mod_key, None)
    removed = False
    if isinstance(entry, dict) and entry.get("filename"):
        jar = inst / "minecraft" / "mods" / str(entry["filename"])
        if jar.exists() and "minecraft-bridge-mod" not in jar.name:
            jar.unlink()
            removed = True
    _save_managed_registry(reg, inst)
    return {"status": "OK", "mod_key": mod_key, "removed": removed}


def studio_cleanup(test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR) -> dict[str, Any]:
    """Remove all Studio-managed shaderpacks, resourcepacks, datapacks, and mods from testbed."""
    inst = assert_test_instance_dir(test_instance_path)
    reg = _load_managed_registry(inst)
    removed: dict[str, list[str]] = {"shaderpacks": [], "resourcepacks": [], "datapacks": [], "mods": []}

    for sp_name in list(reg["shaderpacks"].keys()):
        target = inst / "minecraft" / "shaderpacks" / sp_name
        if target.exists():
            shutil.rmtree(target)
        reg["shaderpacks"].pop(sp_name, None)
        removed["shaderpacks"].append(sp_name)

    for rp_name in list(reg["resourcepacks"].keys()):
        target = inst / "minecraft" / "resourcepacks" / rp_name
        if target.exists():
            shutil.rmtree(target)
        reg["resourcepacks"].pop(rp_name, None)
        removed["resourcepacks"].append(rp_name)

    for dp_name, meta in list(reg["datapacks"].items()):
        world_path = pathlib.Path(meta["world_path"]) if isinstance(meta, dict) and meta.get("world_path") else None
        if world_path and _is_relative_to(world_path.resolve(), inst) and world_path.exists():
            shutil.rmtree(world_path)
        reg["datapacks"].pop(dp_name, None)
        removed["datapacks"].append(dp_name)

    if lifecycle.is_test_instance_running() is None:
        for mod_key, meta in list(reg["mods"].items()):
            if isinstance(meta, dict) and meta.get("filename"):
                jar = inst / "minecraft" / "mods" / str(meta["filename"])
                if jar.exists() and "minecraft-bridge-mod" not in jar.name:
                    jar.unlink()
            reg["mods"].pop(mod_key, None)
            removed["mods"].append(mod_key)

    _save_managed_registry(reg, inst)
    return {"status": "OK", "removed": removed}


def _is_loopback_port_open(port: int) -> bool:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as s:
        s.settimeout(0.35)
        return s.connect_ex(("127.0.0.1", int(port))) == 0


def run_mod_dev_cycle(
    project_dir: str | pathlib.Path,
    prefer_hotswap: bool = True,
    jdwp_port: int = 5005,
    world_name: str = lifecycle.TEST_WORLD_NAME,
    verify_mixin_target: str | None = None,
    verify_registry_id: str | None = None,
    pipeline_steps: list[dict[str, Any]] | None = None,
    test_instance_path: pathlib.Path = lifecycle.TEST_INSTANCE_DIR,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """One-call build -> HotSwap or restart -> deploy -> live log/mixin/registry/pipeline verification."""
    proj = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    build_res = build_mod_project(proj, task="remapJar", allowed_roots=allowed_roots)
    if not build_res["success"]:
        return {"status": "FAILED", "phase": "BUILD", "build": build_res}

    is_prod, prod_pid = lifecycle.is_productive_instance_active()
    if is_prod:
        raise lifecycle.LifecycleSecurityError(
            f"Security Alert: Productive Minecraft instance active (PID {prod_pid}); refusing to start/restart testbed."
        )

    running_pid = lifecycle.is_test_instance_running()
    mode_used = "RESTART_DEPLOY"
    hotswap_result: dict[str, Any] | None = None

    if running_pid is not None and prefer_hotswap and _is_loopback_port_open(jdwp_port):
        hs = hotswap_mod_project(proj, jdwp_port=jdwp_port, mapping_mode="remap", allowed_roots=allowed_roots)
        hotswap_result = hs
        if hs.get("success") and not hs.get("requires_restart"):
            mode_used = "JDWP_HOTSWAP"

    if mode_used != "JDWP_HOTSWAP":
        if running_pid is not None:
            lifecycle.stop_test_instance(pid=running_pid)
        deploy_dev_mod(proj, jar_path=build_res["jar_path"], test_instance_path=test_instance_path, allowed_roots=allowed_roots)
        lifecycle.start_test_instance(join_world=world_name, test_instance_path=test_instance_path)

    with BridgeClient() as client:
        errors = client.get_live_errors(since_id=0, limit=50)
        mixins_dump = client.inspect_mixins(verify_mixin_target).model_dump() if verify_mixin_target else None
        reg_dump = client.query_registry(search_filter=verify_registry_id).model_dump() if verify_registry_id else None
        pipe_dump = client.run_pipeline(steps=pipeline_steps, auto_rollback=True).model_dump() if pipeline_steps else None

    return {
        "status": "OK",
        "mode": mode_used,
        "build": build_res,
        "hotswap": hotswap_result,
        "live_errors_count": errors.count,
        "live_errors": [e.model_dump() for e in errors.errors[:10]],
        "mixins": mixins_dump,
        "registry": reg_dump,
        "pipeline": pipe_dump,
    }


def prepare_runclient_dev_bridge(
    project_dir: str | pathlib.Path,
    jdwp_port: int = 5005,
    bridge_jar_path: str | pathlib.Path | None = None,
    allowed_roots: Sequence[str | pathlib.Path] | None = None,
) -> dict[str, Any]:
    """Generate a non-destructive Gradle init script injecting Bridge + loopback JDWP for Loom runClient."""
    proj = resolve_studio_path(project_dir, allowed_roots=allowed_roots)
    if not (1024 <= int(jdwp_port) <= 65535):
        raise ValueError(f"Invalid JDWP port: {jdwp_port}")

    jar_candidate = (
        pathlib.Path(bridge_jar_path).resolve()
        if bridge_jar_path
        else (BRIDGE_REPO_ROOT / "bridge-mod" / "build" / "libs" / "minecraft-bridge-mod-5.1.0.jar").resolve()
    )
    init_script = proj / "bridge-dev-runclient.gradle"
    escaped_jar = str(jar_candidate).replace("\\", "/")
    init_script.write_text(
        "// Auto-generated by Bridge 5.1 Studio (non-destructive Loom runClient helper)\n"
        "allprojects {\n"
        "    afterEvaluate { proj ->\n"
        "        if (proj.plugins.hasPlugin('fabric-loom')) {\n"
        "            proj.dependencies {\n"
        f"                modLocalRuntime proj.files('{escaped_jar}')\n"
        "            }\n"
        "            proj.tasks.matching { it.name == 'runClient' }.configureEach {\n"
        f"                jvmArgs '-agentlib:jdwp=transport=dt_socket,server=y,suspend=n,address=127.0.0.1:{int(jdwp_port)}'\n"
        "            }\n"
        "        }\n"
        "    }\n"
        "}\n",
        encoding="utf-8",
    )
    return {
        "status": "OK",
        "init_script": str(init_script),
        "bridge_jar": str(jar_candidate),
        "bridge_jar_exists": jar_candidate.exists(),
        "jdwp_address": f"127.0.0.1:{int(jdwp_port)}",
        "command": ".\\gradlew.bat --init-script bridge-dev-runclient.gradle runClient",
    }
