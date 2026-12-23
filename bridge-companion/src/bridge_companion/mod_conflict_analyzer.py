"""Mod Conflict Analyzer for Minecraft Engineering Bridge 4.1.

Detects Mixin collisions, event handler race conditions, registry duplicates,
and double-processing hazards across Fabric mods in 1.21.1.
"""

from __future__ import annotations

import logging
import re
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional, Set

logger = logging.getLogger("ModConflictAnalyzer")


@dataclass
class MixinInjectionPoint:
    mod_id: str
    mixin_class: str
    target_class: str
    target_method: str
    injection_type: str  # Inject, Redirect, ModifyVariable, Overwrite
    at_point: str  # HEAD, RETURN, INVOKE, TAIL
    priority: int = 1000
    cancellable: bool = False


@dataclass
class ModConflict:
    conflict_type: str  # MIXIN_TARGET_COLLISION, OVERWRITE_COLLISION, EVENT_RACE, REGISTRY_COLLISION, DOUBLE_DISPATCH
    severity: str  # CRITICAL, HIGH, MEDIUM, LOW
    involved_mods: List[str]
    target_element: str
    description: str
    technical_details: Dict[str, Any] = field(default_factory=dict)
    resolution: str = ""


@dataclass
class ConflictAnalysisReport:
    timestamp: str
    conflicts_found: int
    critical_count: int
    high_count: int
    conflicts: List[ModConflict] = field(default_factory=list)
    scanned_mods: List[str] = field(default_factory=list)


class ModConflictAnalyzer:
    """Analyzes Fabric mod bytecode, mixin metadata, and registrations to detect conflicts."""

    def __init__(self, workspace_path: Optional[Path] = None):
        self.workspace_path = workspace_path or Path(".")

    def analyze_mixin_injections(
        self, injections: List[MixinInjectionPoint]
    ) -> List[ModConflict]:
        """Detects collisions between multiple mixins targeting identical methods."""
        conflicts: List[ModConflict] = []
        # Group by target_class + target_method
        target_map: Dict[str, List[MixinInjectionPoint]] = {}
        for inj in injections:
            key = f"{inj.target_class}#{inj.target_method}"
            target_map.setdefault(key, []).append(inj)

        for key, points in target_map.items():
            if len(points) <= 1:
                continue

            mods = sorted(list({p.mod_id for p in points}))
            if len(mods) <= 1:
                # Same mod can have multiple mixins intentionally
                continue

            # Check for Overwrite collision
            overwrites = [p for p in points if p.injection_type == "Overwrite"]
            if len(overwrites) >= 2:
                conflicts.append(
                    ModConflict(
                        conflict_type="OVERWRITE_COLLISION",
                        severity="CRITICAL",
                        involved_mods=[p.mod_id for p in overwrites],
                        target_element=key,
                        description=(
                            f"Multiple mods define an @Overwrite on '{key}'. "
                            "This is an unresolvable hard crash at class load time."
                        ),
                        technical_details={"overwrites": [asdict(p) for p in overwrites]},
                        resolution="Replace @Overwrite with non-destructive @Inject or @WrapOperation.",
                    )
                )

            # Check for Redirect / Wrap collisions
            redirects = [p for p in points if p.injection_type in ("Redirect", "ModifyArg")]
            if len(redirects) >= 2:
                conflicts.append(
                    ModConflict(
                        conflict_type="MIXIN_TARGET_COLLISION",
                        severity="HIGH",
                        involved_mods=[p.mod_id for p in redirects],
                        target_element=key,
                        description=f"Multiple mods redirect calls in '{key}'. Redirections cannot be stacked.",
                        technical_details={"redirects": [asdict(p) for p in redirects]},
                        resolution="Use MixinExtras @WrapOperation or @Inject instead of @Redirect.",
                    )
                )

            # Check for cancellation conflicts
            cancellers = [p for p in points if p.cancellable]
            if cancellers and len(points) > 1:
                conflicts.append(
                    ModConflict(
                        conflict_type="EVENT_RACE",
                        severity="MEDIUM",
                        involved_mods=mods,
                        target_element=key,
                        description=(
                            f"Method '{key}' is targeted by {len(points)} mixins across {mods}, "
                            f"and {len(cancellers)} of them may cancel execution."
                        ),
                        technical_details={"points": [asdict(p) for p in points]},
                        resolution="Ensure mixin priorities are explicit and check ci.isCancelled() before acting.",
                    )
                )

        return conflicts

    def analyze_event_handlers(
        self, event_registrations: List[Dict[str, Any]]
    ) -> List[ModConflict]:
        """Detects event handler race conditions and double dispatch across client/server."""
        conflicts: List[ModConflict] = []
        event_map: Dict[str, List[Dict[str, Any]]] = {}

        for reg in event_registrations:
            ev_name = reg.get("event_name", "unknown")
            event_map.setdefault(ev_name, []).append(reg)

        for ev_name, regs in event_map.items():
            mods = sorted(list({r.get("mod_id", "unknown") for r in regs}))
            if len(mods) > 1:
                # Check for double dispatch (lack of side check)
                unprotected_sides = [r for r in regs if not r.get("has_side_guard", True)]
                if unprotected_sides:
                    conflicts.append(
                        ModConflict(
                            conflict_type="DOUBLE_DISPATCH",
                            severity="HIGH",
                            involved_mods=[r.get("mod_id", "") for r in unprotected_sides],
                            target_element=ev_name,
                            description=(
                                f"Event '{ev_name}' registered without side check (!world.isClient()). "
                                "May execute twice on Integrated Server."
                            ),
                            technical_details={"unprotected": unprotected_sides},
                            resolution="Wrap logic in 'if (!world.isClient())' or isolate client-only handlers.",
                        )
                    )

        return conflicts

    def analyze_registry_ids(self, registered_ids: List[str]) -> List[ModConflict]:
        """Detects duplicate identifier registrations across mods."""
        conflicts: List[ModConflict] = []
        seen: Dict[str, str] = {}  # id -> mod_id

        for entry in registered_ids:
            if ":" not in entry:
                continue
            ns, path = entry.split(":", 1)
            if entry in seen:
                conflicts.append(
                    ModConflict(
                        conflict_type="REGISTRY_COLLISION",
                        severity="CRITICAL",
                        involved_mods=[seen[entry], ns],
                        target_element=entry,
                        description=f"Duplicate registration for Identifier '{entry}'. Causes game crash on launch.",
                        technical_details={"id": entry, "first_mod": seen[entry], "second_mod": ns},
                        resolution="Ensure Identifier registrations occur only once per lifecycle.",
                    )
                )
            seen[entry] = ns

        return conflicts

    def run_full_audit(
        self,
        injections: Optional[List[MixinInjectionPoint]] = None,
        event_handlers: Optional[List[Dict[str, Any]]] = None,
        registered_ids: Optional[List[str]] = None,
    ) -> ConflictAnalysisReport:
        all_conflicts: List[ModConflict] = []

        if injections:
            all_conflicts.extend(self.analyze_mixin_injections(injections))
        if event_handlers:
            all_conflicts.extend(self.analyze_event_handlers(event_handlers))
        if registered_ids:
            all_conflicts.extend(self.analyze_registry_ids(registered_ids))

        crit = sum(1 for c in all_conflicts if c.severity == "CRITICAL")
        high = sum(1 for c in all_conflicts if c.severity == "HIGH")

        all_mods = set()
        for c in all_conflicts:
            all_mods.update(c.involved_mods)

        return ConflictAnalysisReport(
            timestamp=datetime.now(timezone.utc).isoformat(),
            conflicts_found=len(all_conflicts),
            critical_count=crit,
            high_count=high,
            conflicts=all_conflicts,
            scanned_mods=sorted(list(all_mods)),
        )
