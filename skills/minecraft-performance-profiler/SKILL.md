---
name: minecraft-performance-profiler
description: Deep performance profiling using live FrametimeRenderMixin frametimes, MSPT/TPS telemetry, ServerTickManager tick control, and GC/JFR regression analysis for Minecraft Fabric 1.21.1.
---

# Minecraft Performance Profiler Skill (Bridge 5.1)

Specialized performance analysis and regression prevention skill for Minecraft Fabric 1.21.1 mods.

## Activation Criteria
Activate this skill whenever:
- Frametimes degrade, micro-stutters occur, or 1%-Low FPS drops significantly.
- Server MSPT exceeds the 50ms Mojang tick budget (< 20 TPS) or chunk BlockEntity density spikes.
- Comparing performance telemetry between Git commits or mod builds.

## Key Performance Indicators (KPIs)
- **Live Render Frametimes (`FrametimeRenderMixin`):** Mean FPS, 1%-Low FPS, P95 & P99 frametimes in nanoseconds via `GET /api/v1/telemetry/frametimes`.
- **Tick Loop:** Real client/server tick durations (`Mean MSPT < 25ms`, 50ms hard budget), TPS (20.0), chunk BlockEntity counts.
- **Shader & Pack Reload Telemetry (`mc_studio`):** `compile_ms` and before/after FPS deltas via `mc_studio(action="shader_ab_test")` plus `reload_ms` on pack reloads.

## Workflow

### 1. Collect Live Telemetry
```python
# Router MCP: mc_diagnose(action="ticks") & mc_diagnose(action="frametimes")
ticks = client.get_tick_diagnostics(samples=100)
frametimes = client.get_frametimes(limit=1000)
```

### 2. Compare Profiles Across Builds / Git Commits
```python
# Router MCP: mc_diagnose(action="regression")
report = client.find_performance_regressions(
    baseline_profile={
        "build_id": "commit_a",
        "mean_fps": 140.0,
        "p1_low_fps": 95.0,
        "mean_mspt": 12.5,
        "p95_mspt": 18.0,
        "gc_pause_total_ms": 15.0,
    },
    target_profile={
        "build_id": "commit_b",
        "mean_fps": 110.0,
        "p1_low_fps": 60.0,
        "mean_mspt": 24.0,
        "p95_mspt": 38.0,
        "gc_pause_total_ms": 55.0,
    },
)
```

### 3. Diagnose Hotspots & GC Churn
- If `mean_mspt` rises > 15%, inspect tick callbacks and isolate tick progression deterministically via `mc_testing(action="tick_control")`.
- If `1%-low` drops > 20%, inspect `FrametimeRenderMixin` outliers alongside `inspect_mixins("MinecraftClient")` to identify expensive HUD/render hooks.
