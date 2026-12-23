"""Shared pytest fixtures for bridge-companion integration tests."""

import os
import pathlib
import secrets
import shutil
import subprocess
import time

import pytest


@pytest.fixture(scope="session")
def bridge_java_server():
    """Start the compiled Java BridgeHttpServer in standalone mode for the entire test session."""
    classes_dir = (
        pathlib.Path(__file__).resolve().parents[2]
        / "bridge-mod"
        / "build"
        / "classes"
        / "java"
        / "main"
    )
    java_exe = shutil.which("java")
    if not java_exe or not classes_dir.is_dir():
        pytest.fail(
            "Put JDK 21 on PATH and run the bridge-mod Gradle build before pytest."
        )
    port = 28898
    token = secrets.token_urlsafe(32)

    cmd = [
        java_exe,
        "-cp",
        str(classes_dir),
        "net.engineeringbridge.server.BridgeHttpServer",
        str(port),
    ]
    proc = subprocess.Popen(
        cmd,
        stdout=subprocess.PIPE,
        stderr=subprocess.PIPE,
        text=True,
        env={**os.environ, "BRIDGE_STANDALONE_TOKEN": token},
    )

    ready = False
    for _ in range(50):
        line = proc.stdout.readline()
        if "BRIDGE_STANDALONE_READY" in line:
            ready = True
            break
        time.sleep(0.1)

    if not ready:
        proc.kill()
        raise RuntimeError("Java BridgeHttpServer failed to start within 5s")

    yield {"port": port, "token": token, "url": f"http://127.0.0.1:{port}"}

    proc.terminate()
    try:
        proc.wait(timeout=2.0)
    except subprocess.TimeoutExpired:
        proc.kill()
