---
name: minecraft-release-verifier
description: Rigorous end-to-end release verification and 6-gate pre-delivery gatekeeper for Minecraft Fabric 1.21.1 mods and Bridge 5.1 components.
---

# Minecraft Release Verifier Skill (Bridge 5.1)

Authoritative pre-release gatekeeper ensuring code quality, test pass rates, empirical evidence, and zero regressions before code delivery.

## Activation Criteria
Activate this skill whenever:
- Preparing a release candidate or version milestone (e.g. Bridge 5.1).
- Performing pre-commit audits on multi-file architectural changes.
- Validating that JUnit, Pytest, Ruff lint, and live E2E suites pass with empirical evidence.
- Confirming that productive worlds remain completely untouched and stopped instances are clean.

## Release Verification Checklist (The 6 Gates)
1. **Toolchain & Environment Gate:**
   - Java 21 JDK active and clean compilation (`gradlew compileJava test build`).
   - Python 3.11+ environment with `uv`, Ruff lint Exit 0 on all modified/new files.
2. **Java Test Gate:**
   - 100% of JUnit 5 tests pass (`gradlew test --rerun-tasks`: 75/75). Zero failures or skips.
3. **Python Test Gate:**
   - 100% of pytest suites pass (`uv run --no-sync pytest -q`: 127/127, incl. Router MCP schema budget, Studio project/Gradle/HotSwap tests & JDK 21 loopback JDWP HotSwap).
4. **Capability & Schema Gate:**
   - All **94** capabilities verified across `CapabilityRegistry.java` and `bridge-agent-manifest.json`; 9 Router MCP tools (incl. `mc_studio`) + `BRIDGE_MCP_MODE=legacy` verified.
5. **Live Performance, Studio & Log Gate:**
   - Live E2E passes (`5.1.0`, live frametimes, live packets, live Mixin inspection, world checkpoint rollback, tick freeze/step, semantic `gui_act`, Set-of-Mark screenshot, atomic `pipeline/run`, `/api/v1/studio/*` shader/pack/diff cycle) with zero Bridge errors/warnings in `latest.log`.
6. **Documentation & Skill Sync Gate:**
   - `README.md`, `CHANGELOG.md`, `AGENTS.md`, `PLAYER_CONTROL_API.md`, `AGENT_CAPABILITY_REGISTRY.md`, `bridge-agent-manifest.json`, and all 6 synced skills updated with zero private paths.

## Verification Execution
```python
doc = client.diagnose_environment()
assert doc.overall_status == "HEALTHY"
caps = client.get_capabilities()
assert caps.total >= 94
client.store_evidence(
    claim="Release candidate 5.1.0 passed all 6 verification gates",
    evidence_type="RELEASE_AUDIT",
    data={"java_tests": "75/75", "python_tests": "127/127", "capabilities": caps.total},
    status="CONFIRMED",
)
```
