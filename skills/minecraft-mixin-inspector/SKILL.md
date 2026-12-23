---
name: minecraft-mixin-inspector
description: Mixin architecture inspection, injection conflict detection, bytecode analysis, and Remap/At verification for Fabric 1.21.1.
---

# Minecraft Mixin Inspector Skill (Bridge 4.1)

Precision mixin engineering, bytecode verification, and collision detection skill for Fabric mods.

## Activation Criteria
Activate this skill whenever:
- A mod fails at launch with `MixinApplyError`, `ClassNotFoundException`, or `NoSuchMethodError`.
- Multiple mods target the same Minecraft method (e.g. `ClientPlayerEntity`, `MinecraftClient`).
- Diagnosing `@Overwrite` or fragile `@Redirect` collisions.
- Validating `@Inject` callback parameters, injection points (`HEAD`, `RETURN`, `INVOKE`), and cancellable flags.

## Mixin Discipline & Best Practices
1. **Never use `@Overwrite` in production:** Always prefer non-destructive `@Inject` or `@WrapOperation` (MixinExtras).
2. **Avoid `@Redirect`:** Prefer `@WrapOperation` or `@ModifyVariable` because two redirects on the same opcode crash the class loader.
3. **Explicit Cancellable Guard:** Only call `ci.cancel()` if the annotation explicitly sets `cancellable = true`. Check `ci.isCancelled()` before acting.
4. **Clean Slices:** Narrow `@Inject` scope using `@Slice` to avoid unexpected multiple injections inside loops.

## Audit Workflow

### Scan Injection Conflicts
```python
# MCP Tool: minecraft_analyze_mod_conflicts
report = client.analyze_mod_conflicts()
for conflict in report.conflicts:
    if conflict.conflict_type in ("MIXIN_TARGET_COLLISION", "OVERWRITE_COLLISION"):
        print(f"CRITICAL COLLISION on {conflict.target_element}: {conflict.description}")
        print(f"Resolution: {conflict.resolution}")
```

### Trace Correlated Mod Injections
```python
# MCP Tool: minecraft_trace_mod
trace = client.begin_mod_trace(
    trace_id="trace_mixin_player_tick",
    action_name="PLAYER_TICK",
    target_block=None
)
# Perform action...
result = client.end_mod_trace("trace_mixin_player_tick")
```
