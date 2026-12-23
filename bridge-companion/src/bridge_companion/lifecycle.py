"""PrismLauncher and Minecraft Process Lifecycle Management for Engineering Testbed.

Guarantees:
- Strict protection of the productive Minecraft instance (never kill, interfere with, or modify).
- Exclusive control and process ownership over the isolated '1.21.1-engineering-test' instance.
- Automatic boot monitoring, health probing, session token auto-discovery, and LIVE adapter verification.
- Safe termination exclusively by tracked PID of the test process.
"""

from __future__ import annotations

import hashlib
import logging
import os
import pathlib
import shutil
import subprocess
import time
from typing import Any

import httpx
import psutil

from bridge_companion.client import BridgeClient, BridgeClientError


class LifecycleSecurityError(RuntimeError):
    """Raised when an operation would violate instance isolation or safety boundaries."""


logger = logging.getLogger("BridgeLifecycle")

# Canonical paths
DEFAULT_PRISM_EXE = pathlib.Path(
    os.environ.get(
        "PRISMLAUNCHER_EXE",
        pathlib.Path.home() / "AppData" / "Local" / "Programs" / "PrismLauncher" / "prismlauncher.exe",
    )
)
PRISM_DATA_DIR = pathlib.Path(
    os.environ.get(
        "PRISMLAUNCHER_DATA_DIR",
        pathlib.Path.home() / "AppData" / "Roaming" / "PrismLauncher",
    )
)
TEST_INSTANCE_DIR = PRISM_DATA_DIR / "instances" / "1.21.1-engineering-test"
PROD_INSTANCE_DIR = PRISM_DATA_DIR / "instances" / "1.21.1"
BRIDGE_PORT = 28888
TEST_WORLD_NAME = "Engineering_Autonomous_Test_World"

STANDARD_TEST_KEYBINDS = {
    "key_key.attack": "key.mouse.left",
    "key_key.use": "key.mouse.right",
    "key_key.forward": "key.keyboard.w",
    "key_key.left": "key.keyboard.a",
    "key_key.back": "key.keyboard.s",
    "key_key.right": "key.keyboard.d",
    "key_key.jump": "key.keyboard.space",
    "key_key.sneak": "key.keyboard.left.shift",
    "key_key.sprint": "key.keyboard.left.control",
    "key_key.drop": "key.keyboard.q",
    "key_key.inventory": "key.keyboard.e",
    "key_key.chat": "key.keyboard.t",
    "key_key.playerlist": "key.keyboard.tab",
    "key_key.pickItem": "key.mouse.middle",
    "key_key.command": "key.keyboard.slash",
    "key_key.socialInteractions": "key.keyboard.p",
    "key_key.screenshot": "key.keyboard.f2",
    "key_key.togglePerspective": "key.keyboard.f5",
    "key_key.swapOffhand": "key.keyboard.f",
    "key_key.saveToolbarActivator": "key.keyboard.c",
    "key_key.loadToolbarActivator": "key.keyboard.x",
    "key_key.advancements": "key.keyboard.l",
    "key_key.hotbar.1": "key.keyboard.1",
    "key_key.hotbar.2": "key.keyboard.2",
    "key_key.hotbar.3": "key.keyboard.3",
    "key_key.hotbar.4": "key.keyboard.4",
    "key_key.hotbar.5": "key.keyboard.5",
    "key_key.hotbar.6": "key.keyboard.6",
    "key_key.hotbar.7": "key.keyboard.7",
    "key_key.hotbar.8": "key.keyboard.8",
    "key_key.hotbar.9": "key.keyboard.9",
    "key_accessories.key.open_accessories_screen": "key.keyboard.h",
    "key_key.examplebridge.open_menu": "key.keyboard.k",
}


STANDARD_TEST_OPTIONS = {
    "skipMultiplayerWarning": "true",
    "tutorialStep": "none",
    "hideBundleTutorial": "true",
}


def is_productive_instance_active() -> tuple[bool, int | None]:
    """Scan active processes to detect if user's productive Minecraft instance is active.

    Returns (True, pid) if productive game is running, (False, None) otherwise.
    """
    for proc in psutil.process_iter(["pid", "name", "cmdline"]):
        try:
            name = (proc.info["name"] or "").lower()
            if "java" in name:
                cmdline = " ".join(proc.info["cmdline"] or []).lower()
                # Check for productive instance directory markers
                is_prod = (
                    "instances\\1.21.1\\" in cmdline
                    or "instances/1.21.1/" in cmdline
                    or "instances\\1.21.1\\natives" in cmdline
                    or "instances/1.21.1/natives" in cmdline
                ) and "1.21.1-engineering-test" not in cmdline
                if is_prod:
                    return True, proc.pid
        except (psutil.NoSuchProcess, psutil.AccessDenied):
            continue
    return False, None


def is_test_instance_running() -> int | None:
    """Check if the dedicated test instance (1.21.1-engineering-test) is running.

    Returns the PID if running, None otherwise.
    """
    for proc in psutil.process_iter(["pid", "name", "cmdline"]):
        try:
            name = (proc.info["name"] or "").lower()
            if "java" in name:
                cmdline = " ".join(proc.info["cmdline"] or []).lower()
                if "1.21.1-engineering-test" in cmdline:
                    return proc.pid
        except (psutil.NoSuchProcess, psutil.AccessDenied):
            continue
    return None


def cleanup_test_locks(test_instance_path: pathlib.Path = TEST_INSTANCE_DIR) -> int:
    """Remove stale session.lock files in test instance saves directory.

    Guarantees:
    - Strictly rejects any path outside '1.21.1-engineering-test'.
    - Never deletes session.lock files while a test process is actively running.
    """
    canonical = test_instance_path.resolve()
    if "1.21.1-engineering-test" not in str(canonical).lower():
        raise PermissionError(
            f"Security Alert: cleanup_test_locks is restricted to 1.21.1-engineering-test. Attempted path: {canonical}"
        )

    if is_test_instance_running() is not None:
        logger.info(
            "Test instance process is currently active; preserving session.lock to protect world integrity."
        )
        return 0

    cleaned = 0
    saves_dir = test_instance_path / "minecraft" / "saves"
    if saves_dir.exists():
        for lock_file in saves_dir.glob("*/session.lock"):
            try:
                lock_file.unlink(missing_ok=True)
                cleaned += 1
                logger.info("Cleaned up stale session lock: %s", lock_file)
            except OSError as e:
                logger.debug("Could not remove lock file %s: %s", lock_file, e)
    return cleaned


def ensure_test_keybinds(test_instance_path: pathlib.Path = TEST_INSTANCE_DIR) -> bool:
    """Ensure standard keybindings exist in the TEST instance's options.txt.

    GUARANTEE: Modifies ONLY the test instance. Never touches productive options.
    """
    options_file = test_instance_path / "minecraft" / "options.txt"
    if not options_file.parent.exists():
        logger.warning(
            "Test instance directory does not exist: %s", test_instance_path
        )
        return False

    all_target_configs = {**STANDARD_TEST_KEYBINDS, **STANDARD_TEST_OPTIONS}

    existing_lines: list[str] = []
    existing_keys: dict[str, str] = {}
    if options_file.exists():
        existing_lines = options_file.read_text(encoding="utf-8").splitlines()
        for line in existing_lines:
            if ":" in line:
                k, v = line.split(":", 1)
                existing_keys[k.strip()] = v.strip()

    updated = False
    new_lines: list[str] = []
    processed_keys: set[str] = set()

    for line in existing_lines:
        if ":" in line:
            k, _ = line.split(":", 1)
            k = k.strip()
            if k in all_target_configs:
                expected_val = all_target_configs[k]
                if existing_keys.get(k) != expected_val:
                    new_lines.append(f"{k}:{expected_val}")
                    updated = True
                else:
                    new_lines.append(line)
                processed_keys.add(k)
            else:
                new_lines.append(line)
        else:
            new_lines.append(line)

    for k, v in all_target_configs.items():
        if k not in processed_keys:
            new_lines.append(f"{k}:{v}")
            updated = True

    if updated:
        options_file.write_text("\n".join(new_lines) + "\n", encoding="utf-8")
        logger.info(
            "Standard keybinds and options restored in test instance: %s", options_file
        )
    return updated


def deploy_mod_to_test_instance(
    built_jar: pathlib.Path | None = None,
    test_instance_path: pathlib.Path = TEST_INSTANCE_DIR,
) -> tuple[pathlib.Path, str]:
    """Copy the newly built Engineering Bridge JAR into the test instance mods folder.

    Safety: Fails immediately if test instance is currently running.
    """
    running_pid = is_test_instance_running()
    if running_pid is not None:
        raise RuntimeError(
            f"Cannot deploy JAR while test instance is running (PID {running_pid}). Stop it first."
        )

    if built_jar is None:
        candidate = (
            pathlib.Path(__file__).resolve().parent.parent.parent.parent
            / "bridge-mod"
            / "build"
            / "libs"
            / "minecraft-bridge-mod-4.1.0.jar"
        )
        if not candidate.exists():
            # Fallback to any minecraft-bridge-mod-*.jar excluding sources
            candidates = sorted(
                (pathlib.Path(__file__).resolve().parent.parent.parent.parent / "bridge-mod" / "build" / "libs").glob("minecraft-bridge-mod-*.jar")
            )
            valid = [c for c in candidates if "sources" not in c.name]
            if valid:
                candidate = valid[-1]
            else:
                raise FileNotFoundError(
                    f"Built JAR not found at candidate path: {candidate}"
                )
        built_jar = candidate

    mods_dir = test_instance_path / "minecraft" / "mods"
    mods_dir.mkdir(parents=True, exist_ok=True)
    # Remove older versions if present
    for old_jar in mods_dir.glob("minecraft-bridge-mod-*.jar"):
        if old_jar.name != built_jar.name:
            try:
                old_jar.unlink(missing_ok=True)
            except OSError:
                pass
    target_jar = mods_dir / built_jar.name

    shutil.copy2(built_jar, target_jar)
    sha256 = hashlib.sha256(target_jar.read_bytes()).hexdigest()
    logger.info("Deployed JAR to test instance: %s (SHA-256: %s)", target_jar, sha256)
    return target_jar, sha256


def start_test_instance(
    timeout_seconds: float = 90.0,
    join_world: str | None = TEST_WORLD_NAME,
    prism_exe: pathlib.Path = DEFAULT_PRISM_EXE,
    test_instance_path: pathlib.Path = TEST_INSTANCE_DIR,
) -> dict[str, Any]:
    """Start isolated test instance via PrismLauncher, verify LIVE adapter and optionally join world."""
    # 1. Productive instance conflict check
    is_prod, prod_pid = is_productive_instance_active()
    if is_prod:
        raise RuntimeError(
            f"Conflict: Productive Minecraft instance is currently running (PID {prod_pid}). "
            "Aborting test start to protect player session."
        )

    # 2. Check if already running
    running_pid = is_test_instance_running()
    if running_pid is not None:
        logger.info(
            "Test instance is already running with PID %d. Verifying HTTP bridge...",
            running_pid,
        )
    else:
        # 3. Ensure test keybinds and clean stale locks
        cleanup_test_locks(test_instance_path)
        ensure_test_keybinds(test_instance_path)

        # 4. Launch via PrismLauncher CLI
        if not prism_exe.exists():
            raise FileNotFoundError(f"PrismLauncher not found at {prism_exe}")

        cmd = [str(prism_exe), "-l", "1.21.1-engineering-test"]
        logger.info("Launching test instance via command: %s", cmd)
        subprocess.Popen(
            cmd,
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
            creationflags=subprocess.DETACHED_PROCESS
            if hasattr(subprocess, "DETACHED_PROCESS")
            else 0,
        )

        # 5. Wait for javaw.exe process to spawn
        spawn_deadline = time.time() + 30.0
        while time.time() < spawn_deadline:
            running_pid = is_test_instance_running()
            if running_pid is not None:
                logger.info("Detected spawned test process with PID %d", running_pid)
                break
            time.sleep(1.0)

        if running_pid is None:
            raise TimeoutError(
                "Timed out waiting for test instance process to spawn via PrismLauncher."
            )

    # 6. Poll Bridge HTTP health endpoint until server responds
    token_file = test_instance_path / "minecraft" / "config" / ".bridge_token"
    health_url = f"http://127.0.0.1:{BRIDGE_PORT}/api/v1/health"
    deadline = time.time() + timeout_seconds
    bridge_ready = False

    while time.time() < deadline:
        try:
            with httpx.Client(timeout=2.0) as http_client:
                resp = http_client.get(health_url)
                if resp.status_code == 200:
                    bridge_ready = True
                    break
        except (httpx.HTTPError, OSError) as e:
            logger.debug("Waiting for bridge server to become healthy: %s", e)
        time.sleep(1.5)

    if not bridge_ready:
        raise TimeoutError(
            f"Timed out after {timeout_seconds}s waiting for Bridge HTTP server at {health_url}"
        )

    # 7. Discover session token
    token = None
    if token_file.exists():
        try:
            token = token_file.read_text(encoding="utf-8").strip()
        except OSError as e:
            logger.warning("Could not read session token file: %s", e)

    client = BridgeClient(
        base_url=f"http://127.0.0.1:{BRIDGE_PORT}",
        token=token,
    )

    # 7b. Wait for Minecraft client to finish resource loading and reach TitleScreen or InGame
    logger.info("Waiting for Minecraft GUI to initialize and reach TitleScreen...")
    gui_deadline = time.time() + 45.0
    while time.time() < gui_deadline:
        try:
            st = client.get_player_state()
            if st.in_game:
                break
            gui = client.get_gui_state()
            if gui.has_active_screen:
                screen_cls = (gui.screen_class or "").lower()
                screen_title = (gui.screen_title or "").lower()
                if "title" in screen_cls or "442" in screen_cls or "title" in screen_title or "titel" in screen_title:
                    logger.info("Minecraft TitleScreen reached: %s (%s)", gui.screen_title, gui.screen_class)
                    time.sleep(2.0)  # Brief settling pause for background workers
                    break
        except (BridgeClientError, httpx.HTTPError, OSError) as e:
            logger.debug("Waiting for title screen: %s", e)
        time.sleep(1.0)

    # 8. Query state and verify LIVE adapter
    state = client.get_player_state()
    adapter_type = state.adapter_type
    is_live = state.is_live

    # 9. Optionally join world if specified and not already in that world
    world_status = "NOT_JOINED"
    if join_world:
        current_world = state.world.name if state.world else None
        if current_world != join_world:
            logger.info(
                "Joining test world '%s' (current world: '%s')...",
                join_world,
                current_world,
            )
            try:
                res = client.join_world(world_name=join_world, wait_for_ready=False)
                world_status = res.status
                # Wait for world load and handle potential experimental warning dialog
                deadline = time.time() + 25.0
                while time.time() < deadline:
                    time.sleep(1.0)
                    try:
                        st = client.get_player_state()
                        if st.in_game and st.world:
                            world_status = "JOINED"
                            state = st
                            break
                        gui = client.get_gui_state()
                        if gui.has_active_screen and gui.screen_title:
                            low_title = gui.screen_title.lower()
                            if "experimental" in low_title or "backup" in low_title:
                                logger.info("Auto-confirming dialog on screen: %s", gui.screen_title)
                                client.click_gui_button(widget_index=1)
                    except (BridgeClientError, httpx.HTTPError):
                        pass
            except BridgeClientError as e:
                world_status = f"FAILED: {e}"
                logger.warning("Could not join test world '%s': %s", join_world, e)
        else:
            world_status = "ALREADY_IN_WORLD"

    return {
        "status": "READY",
        "pid": running_pid,
        "adapter_type": adapter_type,
        "is_live": is_live,
        "world": state.world.name if state.world else None,
        "world_join_status": world_status,
        "port": BRIDGE_PORT,
    }


def stop_test_instance(
    pid: int | None = None,
    timeout_seconds: float = 8.0,
    clean_world_save: bool = True,
) -> dict[str, Any]:
    """Gracefully disconnect from world and terminate ONLY the isolated test instance.

    Guarantees never to kill any other process or the productive instance.
    """
    if pid is None:
        pid = is_test_instance_running()

    if pid is None:
        return {"status": "ALREADY_STOPPED", "pid": None}

    # Verify PID matches test instance
    try:
        proc = psutil.Process(pid)
        cmdline = " ".join(proc.cmdline() or []).lower()
        if "1.21.1-engineering-test" not in cmdline:
            raise LifecycleSecurityError(
                f"Safety check failed: PID {pid} does not belong to '1.21.1-engineering-test'. Refusing to terminate."
            )
    except psutil.NoSuchProcess:
        return {"status": "ALREADY_STOPPED", "pid": pid}

    # 1. Graceful world exit via bridge client if responsive
    if clean_world_save:
        try:
            client = BridgeClient(base_url=f"http://127.0.0.1:{BRIDGE_PORT}")
            client.leave_world()
            time.sleep(2.0)
        except (BridgeClientError, httpx.HTTPError, OSError) as e:
            logger.debug("Graceful world leave skipped or failed: %s", e)

    # 2. Terminate the verified test process
    try:
        proc.terminate()
        try:
            proc.wait(timeout=timeout_seconds)
        except psutil.TimeoutExpired:
            logger.warning(
                "Process %d did not terminate within %ss, forcing kill.",
                pid,
                timeout_seconds,
            )
            proc.kill()
            proc.wait(timeout=3.0)
    except psutil.NoSuchProcess:
        pass

    cleanup_test_locks()
    return {"status": "STOPPED", "pid": pid}


def get_lifecycle_status() -> dict[str, Any]:
    """Query comprehensive lifecycle and environment safety status."""
    is_prod, prod_pid = is_productive_instance_active()
    test_pid = is_test_instance_running()

    bridge_health = "OFFLINE"
    adapter_type = "UNKNOWN"
    is_live = False
    in_game = False
    current_world = None

    if test_pid is not None:
        try:
            with httpx.Client(timeout=2.0) as http_client:
                r = http_client.get(f"http://127.0.0.1:{BRIDGE_PORT}/api/v1/health")
                if r.status_code == 200:
                    bridge_health = "HEALTHY"
        except (httpx.HTTPError, OSError):
            bridge_health = "STARTING"

        if bridge_health == "HEALTHY":
            try:
                client = BridgeClient(base_url=f"http://127.0.0.1:{BRIDGE_PORT}")
                st = client.get_player_state()
                adapter_type = st.adapter_type
                is_live = st.is_live
                in_game = st.in_game
                current_world = st.world.name if st.world else None
            except BridgeClientError:
                pass

    return {
        "productive_instance": {
            "active": is_prod,
            "pid": prod_pid,
            "safety_verdict": "SAFE" if not is_prod else "USER_ACTIVE",
        },
        "test_instance": {
            "running": test_pid is not None,
            "pid": test_pid,
            "bridge_health": bridge_health,
            "adapter_type": adapter_type,
            "is_live": is_live,
            "in_game": in_game,
            "current_world": current_world,
        },
        "target_paths": {
            "test_instance": str(TEST_INSTANCE_DIR),
            "prism_exe": str(DEFAULT_PRISM_EXE),
        },
    }
