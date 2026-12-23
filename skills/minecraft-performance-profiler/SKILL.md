---
name: minecraft-performance-profiler
description: Deep performance profiling, frametime jitter analysis, tick MSPT/TPS telemetry, and GC/JFR regression analysis for Minecraft Fabric 1.21.1.
---

# Minecraft Performance Profiler Skill (Bridge 4.1)

Specialized performance analysis and regression prevention skill for Minecraft Fabric 1.21.1 mods.

## Activation Criteria
Activate this skill whenever:
- Frametimes degrade, micro-stutters occur, or 1%-Low FPS drops significantly.
- Server MSPT exceeds the 50ms Mojang tick budget (< 20 TPS).
- Memory churn or GC pause spikes (> 30ms) are detected.
- Comparing performance telemetry between Git commits or mod builds.
- Measuring Bridge instrumentation overhead vs mod logic.

## Key Performance Indicators (KPIs)
- **Frametimes:** Mean FPS, 1%-Low FPS, P95 & P99 frametimes, frametime jitter variance.
- **Tick Loop:** Mean MSPT (< 25ms target, 50ms hard limit), P95 MSPT, TPS (20.0), Tick spikes (> 50ms).
- **JVM Runtime:** Heap allocation rate, Garbage Collector pause duration and pause count.
- **Flight Recorder:** Java Flight Recorder (JFR) sampling for hotspot method identification.

## Workflow

### 1. Collect Telemetry
```python
# MCP Tool: minecraft_diagnostics_ticks
ticks = client.get_diagnostics_ticks(samples=100)

# Query frametimes ring buffer
frametimes = client.get_frametimes()
```

### 2. Compare Profiles Across Builds / Git Commits
```python
# MCP Tool: minecraft_find_performance_regressions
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
    }
)
```

### 3. Diagnose Hotspots & GC Churn
- If `mean_mspt` increased > 15%, inspect tick event callbacks and unpooled loop object instantiations.
- If `1%-low` dropped > 20%, inspect synchronized blocks or long file I/O on render/tick threads.
- If GC pauses expanded > 30%, inspect large transient collections or NBT/Component string serialization.
