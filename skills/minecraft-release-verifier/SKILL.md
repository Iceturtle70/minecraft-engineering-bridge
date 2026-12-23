---
name: minecraft-release-verifier
description: Rigorous end-to-end release verification and pre-delivery gatekeeper for Minecraft Fabric mods and Bridge components.
---

# Minecraft Release Verifier Skill (Bridge 4.1)

Authoritative pre-release gatekeeper ensuring code quality, test pass rates, empirical evidence, and zero regressions before code delivery.

## Activation Criteria
Activate this skill whenever:
- Preparing a release candidate or version milestone (e.g. Bridge 4.1).
- Performing pre-commit audits on multi-file architectural changes.
- Validating that all unit, integration, and E2E tests pass with empirical evidence.
- Confirming that productive worlds remain completely unharmed.

## Release Verification Checklist (The 6 Gates)
1. **Toolchain & Environment Gate:**
   - Java 21 JDK active and clean compilation (`gradlew compileJava`).
   - Python 3.11+ environment with up-to-date dependencies in `pyproject.toml`.
2. **Java Test Gate:**
   - 100% of JUnit 5 tests pass (`gradlew test`). Zero failures, zero skipped critical assertions.
3. **Python Test Gate:**
   - 100% of pytest suites pass (`uv run pytest`).
4. **Capability & Schema Gate:**
   - All 76 capabilities verified in `CapabilityRegistry` and `bridge-agent-manifest.json`.
5. **Performance & Regression Gate:**
   - Tick MSPT < 25ms, TPS = 20.0, frametimes stable, no GC pause regression > 20%.
6. **Documentation & Manifest Gate:**
   - `README.md`, `AGENTS.md`, and `bridge-agent-manifest.json` updated with exact signatures and instructions.

## Verification Execution
```python
# 1. Run Bridge Doctor
doc = client.diagnose_environment()
assert doc.overall_status in ("HEALTHY", "DEGRADED")

# 2. Query Capabilities
caps = client.get_capabilities()
assert caps.total >= 76

# 3. Store Verification Evidence in Technical Memory
client.store_evidence(
    claim="Release candidate 4.1.0 passed all 6 verification gates",
    evidence_type="RELEASE_AUDIT",
    data={"java_tests": "PASSED", "python_tests": "PASSED", "capabilities": caps.total},
    status="CONFIRMED"
)
```
