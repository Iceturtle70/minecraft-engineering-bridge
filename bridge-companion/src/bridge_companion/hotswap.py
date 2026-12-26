"""Loopback-only JDK 21 JDWP live class HotSwap client."""

from __future__ import annotations

import json
import os
import pathlib
import subprocess
import time
from typing import Any

from bridge_companion.bridge_doctor import BridgeDoctor

HELPER_JAVA_PATH = pathlib.Path(__file__).resolve().parent / "jdwp_helper" / "LoopbackJdwpHotSwapper.java"


def _find_jdk21_java_exe() -> str:
    """Locate JDK 21 java executable needed for jdk.jdi VirtualMachineManager."""
    candidates: list[pathlib.Path] = []
    java_home = os.environ.get("JAVA_HOME")
    if java_home:
        candidates.append(pathlib.Path(java_home) / "bin" / "java.exe")
    corretto_root = pathlib.Path(r"C:\Program Files\Amazon Corretto")
    if corretto_root.exists():
        for entry in sorted(corretto_root.glob("jdk21*"), reverse=True):
            candidates.append(entry / "bin" / "java.exe")
    for cand in candidates:
        if cand.exists():
            return str(cand)
    java_bin = BridgeDoctor()._check_java().data.get("java_exe") if hasattr(BridgeDoctor, "_check_java") else None
    if java_bin and pathlib.Path(str(java_bin)).exists():
        return str(java_bin)
    return "java"


def hotswap_classes(
    class_mappings: dict[str, str | pathlib.Path],
    port: int = 5005,
    host: str = "127.0.0.1",
    timeout_seconds: float = 20.0,
) -> dict[str, Any]:
    """Redefine already-loaded classes over loopback JDWP without restarting the test JVM."""
    if host not in ("127.0.0.1", "localhost", "::1"):
        raise ValueError(f"Security rejection: JDWP HotSwap is restricted to loopback hosts, got {host!r}")
    if not class_mappings:
        raise ValueError("class_mappings must not be empty")
    if not (1024 <= int(port) <= 65535):
        raise ValueError(f"Invalid JDWP port: {port}")

    specs: list[str] = []
    for fqcn, cls_path in class_mappings.items():
        p = pathlib.Path(cls_path).resolve()
        if not p.exists() or not p.is_file():
            raise FileNotFoundError(f"Class file not found for HotSwap: {p}")
        specs.append(f"{fqcn}={p}")

    java_exe = _find_jdk21_java_exe()
    cmd = [java_exe, str(HELPER_JAVA_PATH), str(int(port)), *specs]
    t0 = time.monotonic()
    proc = subprocess.run(
        cmd,
        capture_output=True,
        text=True,
        timeout=timeout_seconds,
        check=False,
    )
    elapsed_ms = int((time.monotonic() - t0) * 1000)

    stdout = proc.stdout.strip().splitlines()
    if stdout:
        try:
            data = json.loads(stdout[-1])
            data.setdefault("duration_ms", elapsed_ms)
            return data
        except json.JSONDecodeError:
            pass

    return {
        "success": False,
        "duration_ms": elapsed_ms,
        "error": proc.stderr.strip() or proc.stdout.strip() or f"HotSwap exited with code {proc.returncode}",
    }
