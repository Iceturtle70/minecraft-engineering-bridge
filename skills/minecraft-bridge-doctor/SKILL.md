---
name: minecraft-bridge-doctor
description: Autonomous system health inspection, toolchain verification, environment diagnostics, and non-destructive self-repair for the Minecraft Engineering Bridge.
---

# Minecraft Bridge Doctor Skill (Bridge 4.1)

Comprehensive diagnostic and self-healing toolchain skill for maintaining the Minecraft Engineering Bridge and agent environment.

## Activation Criteria
Activate this skill whenever:
- Starting work on the Bridge or verifying setup in a new session.
- Experiencing connection errors, HTTP 401/500, or tool execution timeouts.
- Verifying Java 21, Python 3.11+, Fabric Loader, or PrismLauncher testbed status.
- Validating that productive Minecraft instances and worlds are safely quarantined.
- Re-synchronizing session tokens, keybindings, or agent skills.

## Architecture & Inspection Scope
The Bridge Doctor conducts multi-layered audits across 5 key dimensions:
1. **TOOLCHAIN:** JDK 21+ verification, Python 3.11+ version, Gradle 8.10.2 / Fabric Loom integrity.
2. **SECURITY:** Loopback-only binding (`127.0.0.1`), productive world quarantine protection.
3. **INSTANCE:** PrismLauncher `1.21.1-engineering-test` instance, `options.txt` (`fullscreen:false`), `.bridge_token`.
4. **SKILLS:** Presence and consistency of all 6 core skills in repo and `~/.gemini/config/skills/`.
5. **CONNECTIVITY:** Live REST API health (`/api/v1/health`), capability count (>= 76), and MCP protocol readiness.

## Workflows

### 1. Diagnose Environment
```python
# MCP Tool: minecraft_doctor_diagnose
report = client.diagnose_environment(check_network=True)
print(f"Overall Status: {report.overall_status}")
for check in report.checks:
    print(f"[{check.status}] {check.name}: {check.message}")
```

### 2. Autonomous Non-Destructive Repair
```python
# MCP Tool: minecraft_doctor_repair
repair_report = client.repair_environment(
    targets=["sync_skills", "testbed_token", "testbed_options"],
    dry_run=False
)
print(f"Repairs Succeeded: {repair_report.succeeded}/{repair_report.total_attempted}")
```
