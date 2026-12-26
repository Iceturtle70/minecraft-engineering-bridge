---
name: minecraft-mixin-inspector
description: Live JVM SpongeMixin inspection, injection conflict detection, ModernFix-resilient MixinProcessor querying, bytecode verification, and Remap/At checks for Fabric 1.21.1.
---

# Minecraft Mixin Inspector Skill (Bridge 5.1)

Precision mixin engineering, live JVM introspection, bytecode verification, and collision detection skill for Fabric 1.21.1 mods.

## Activation Criteria
Activate this skill whenever:
- A mod fails at launch with `MixinApplyError`, `ClassNotFoundException`, or `NoSuchMethodError`.
- Multiple mods target the same Minecraft class (`MinecraftClient`, `HandledScreen`, `ClientConnection`, `ClientPlayerEntity`).
- Checking which mods inject into a target class at runtime (including with ModernFix installed).
- Validating refmap Intermediary mappings and `@Inject`/`@WrapOperation`/`@Redirect` priorities.

## Mixin Discipline & Best Practices
1. **Never use `@Overwrite` in production:** Always prefer non-destructive `@Inject` or `@WrapOperation` (MixinExtras).
2. **Avoid `@Redirect`:** Prefer `@WrapOperation` or `@ModifyVariable` because two redirects on the same opcode crash the class loader.
3. **Explicit Cancellable Guard:** Only call `ci.cancel()` when `cancellable = true`.
4. **Verify Refmap & Live Load:** Confirm target mixins appear in `mc_diagnose(action="mixins")` with zero entries in `mc_diagnose(action="errors")`.

## Live Inspection & Audit Workflow

### Inspect Applied Mixins in the Live JVM
`GET /api/v1/diagnostics/mixins` (`LiveMixinInspector`) reads live `MixinProcessor` configs and `mixinMapping` directly, resolving both Yarn and Intermediary names (`MinecraftClient`, `HandledScreen`, `ClientConnection`, `*`):
```python
# Router MCP: mc_diagnose(action="mixins", params={"target": "HandledScreen"})
res = client.inspect_mixins("HandledScreen")
for m in res.mixins:
    print(f"[{m.priority}] {m.mixin_class} ({m.owner_mod_id}) -> {m.targets}")
```

### Audit Injection Collisions & Trace Execution
```python
# Router MCP: mc_diagnose(action="mod_conflicts")
conflicts = client.analyze_mod_conflicts()

# Router MCP: mc_diagnose(action="trace_begin" | "trace_end")
client.begin_mod_trace(trace_id="trace_mixin_check", action_name="GUI_INTERACT")
result = client.end_mod_trace("trace_mixin_check")
```
