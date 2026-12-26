---
name: minecraft-mod-debugger
description: Root-cause debugging and fault diagnosis for Minecraft Fabric 1.21.1 mods. Correlates LiveLogSentinel errors, live Mixins, Java exceptions, Fabric events, packet dumps, and game state deltas into CONFIRMED, PROBABLE, or HYPOTHETICAL causes.
---

# Minecraft Mod Debugger Skill (Bridge 5.1)

Expert debugging skill for autonomous AI engineering agents working on Minecraft Fabric 1.21.1 mods.

## Activation Criteria
Activate this skill whenever:
- A mod crashes during launch, tick loop, or player interaction.
- Java exceptions or silent warnings appear in logs (`NullPointerException`, `ClassCastException`, `NoSuchMethodError`, `MixinApplyError`).
- A mod feature or item ability silently fails to activate.
- Event listeners or mixins are being swallowed or conflicting with other mods.
- Investigating network desynchronization (`ClientConnectionPacketMixin`) or abnormal packet bursts.

## Prerequisites
- Minecraft Engineering Bridge 5.1 running on `127.0.0.1:28888` (`X-Bridge-Token` auto-discovered).
- Target instance running in isolated windowed testbed (`Engineering_Autonomous_Test_World`, warm-standby or on-demand).

## Diagnostic Protocol (Root-Cause Triangulation)

### Step 1: Query Live Errors, Events, Packets & Mixins
Use compact Router MCP calls (`mc_diagnose`) or `BridgeClient`:
```python
# Router MCP: mc_diagnose(action="errors"|"events"|"packets"|"ticks"|"mixins")
live_errors = client.get_live_errors(since_id=0, limit=50)
events = client.query_events(limit=50)
client.set_packet_tracing(True)
packets = client.query_packets(limit=50)
ticks = client.get_tick_diagnostics(samples=60)
mixins = client.inspect_mixins("HandledScreen")
```
> Note: Mutating Bridge actions also piggyback unread `LiveLogSentinel` errors directly under `live_errors`.

### Step 2: Correlate and Classify Root Cause
Invoke the root cause analyzer with the stacktrace, `LiveLogSentinel` errors, or git diff:
```python
# Router MCP: mc_diagnose(action="root_cause")
report = client.analyze_root_cause(
    raw_stacktrace=stacktrace_str,
    logs=log_lines,
    git_diff_summary=diff_summary
)
```
Evidence tiers:
- `CONFIRMED`: Directly evidenced by stacktraces, exception causes, cancelled events, or assertion failures.
- `PROBABLE`: Strong indicators (tick spikes during mod event, live Mixin priority collision).
- `HYPOTHETICAL`: Plausible leads requiring isolated reproduction.

### Step 3: Live Mixin & Mod Conflict Audit
```python
# Router MCP: mc_diagnose(action="mod_conflicts")
conflicts = client.analyze_mod_conflicts()
```

### Step 4: Reproduce, HotSwap, Shader/Pack Triage & Record Evidence
1. Reproduce deterministically via `mc_pipeline` (`auto_rollback=True`) or mock adapter.
2. For Iris GLSL shader compile errors or pack reload failures, inspect structured diagnostics via `mc_studio(action="shader_reload"|"shader_status"|"resourcepack_reload"|"datapack_reload")`.
3. For pure-method body fixes in a debug-enabled testbed, apply incremental build + loopback HotSwap via `mc_studio(action="mod_hotswap")` or `mc_lifecycle(action="hotswap")`.
4. Verify MSPT < 50ms, zero new `live_errors`, and store proof via `mc_diagnose(action="store_evidence")`.
