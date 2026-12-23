---
name: minecraft-mod-debugger
description: Root-cause debugging and fault diagnosis for Minecraft Fabric 1.21.1 mods. Correlates logs, Java exceptions, Fabric events, packet dumps, and game state deltas into CONFIRMED, PROBABLE, or HYPOTHETICAL causes.
---

# Minecraft Mod Debugger Skill (Bridge 4.1)

Expert debugging skill for autonomous AI engineering agents working on Minecraft Fabric 1.21.1 mods.

## Activation Criteria
Activate this skill whenever:
- A mod crashes during launch, tick loop, or player interaction.
- Java exceptions appear in logs (`NullPointerException`, `ClassCastException`, `NoSuchMethodError`, `MixinApplyError`).
- A mod feature or item ability silently fails to activate.
- Event listeners are being swallowed or conflicting with other mods.
- Investigating network desynchronization or abnormal packet bursts.

## Prerequisites
- Minecraft Engineering Bridge 4.1 running on `127.0.0.1:28888`.
- Valid test session token (`X-Bridge-Token`).
- Target instance running in isolated windowed testbed (`Engineering_Autonomous_Test_World`).

## Diagnostic Protocol (Root-Cause Triangulation)

### Step 1: Collect Telemetry & Logs
Query recent event ring buffers and chat logs:
```python
# MCP Tool: minecraft_diagnostics_events
events = client.get_diagnostics_events(limit=50)

# MCP Tool: minecraft_diagnostics_packets
packets = client.get_diagnostics_packets(limit=50)

# MCP Tool: minecraft_diagnostics_ticks
ticks = client.get_diagnostics_ticks(samples=60)
```

### Step 2: Correlate and Classify Root Cause
Invoke the advanced root cause analyzer with the raw stacktrace or error logs:
```python
# MCP Tool: minecraft_analyze_root_cause
report = client.analyze_root_cause(
    raw_stacktrace=stacktrace_str,
    logs=log_lines,
    git_diff_summary=diff_summary
)
```
The engine classifies findings into three evidence tiers:
- `CONFIRMED`: Root causes directly evidenced by stacktraces, exception causes, cancelled events, or assertion failures.
- `PROBABLE`: Strong indicators (e.g. correlated tick spikes during specific mod event, mixin injection collision on same method).
- `HYPOTHETICAL`: Plausible explanations requiring further test execution or isolated reproduction.

### Step 3: Mod Conflict & Mixin Audit
Check if another installed mod conflicts with target classes or event handlers:
```python
# MCP Tool: minecraft_analyze_mod_conflicts
conflicts = client.analyze_mod_conflicts()
```

### Step 4: Isolate & Formulate Minimal Fix
1. Reproduce in mock adapter or isolated test world.
2. Develop minimal targeted fix (preserving comments and architecture).
3. Verify that all assertions pass and tick MSPT remains under 50ms.
4. Record empirical evidence in technical memory via `minecraft_store_evidence`.
