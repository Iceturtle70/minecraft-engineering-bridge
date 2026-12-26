---
name: minecraft-bridge-doctor
description: Autonomous system health inspection, toolchain verification, warm-standby & loopback JDWP configuration, and non-destructive self-repair for Minecraft Engineering Bridge 5.1.
---

# Minecraft Bridge Doctor Skill (Bridge 5.1)

Comprehensive diagnostic and self-healing toolchain skill for maintaining the Minecraft Engineering Bridge 5.1 and agent environment.

## Activation Criteria
Activate this skill whenever:
- Starting work on the Bridge or verifying setup in a new session.
- Experiencing connection errors, HTTP 401/500, or tool execution timeouts.
- Verifying Java 21, Python 3.11+, Fabric Loader, or PrismLauncher testbed status (`1.21.1-engineering-test`).
- Enabling warm-standby watchdog, loopback JDWP HotSwap (`configure_jdwp`), or deploying freshly built JARs (`deploy_mod`).
- Re-synchronizing `.bridge_token`, keybindings, or agent skills.

## Architecture & Inspection Scope
The Bridge Doctor conducts multi-layered audits across 5 key dimensions:
1. **TOOLCHAIN:** JDK 21+ verification, Python 3.11+ version, Fabric Loom integrity.
2. **SECURITY:** Loopback-only binding (`127.0.0.1`), productive world quarantine, JDWP loopback restriction.
3. **INSTANCE:** Isolated `1.21.1-engineering-test` instance, `options.txt` (`fullscreen:false`), `.bridge_token`, `warm_standby` watchdog status.
4. **SKILLS:** Presence and consistency of all 6 core skills in repo and `~/.gemini/config/skills/`.
5. **CONNECTIVITY:** Live REST API health (`bridge_version == "5.1.0"`), capability count (`>= 94`), and Router MCP readiness (9 tools including `mc_studio`).

## Workflows

### 1. Diagnose Environment
```python
# Router MCP: mc_diagnose(action="doctor", params={"check_live_network": True})
report = client.diagnose_environment(check_network=True)
print(f"Overall Status: {report.overall_status}")
```

### 2. Autonomous Non-Destructive Repair & Lifecycle Controls
```python
# Router MCP: mc_diagnose(action="repair")
repair_report = client.repair_environment(
    targets=["sync_skills", "testbed_token", "testbed_options"],
    dry_run=False,
)

# Router MCP: mc_lifecycle(action="start"|"warm_status"|"configure_jdwp"|"hotswap"|"deploy_mod")
```
