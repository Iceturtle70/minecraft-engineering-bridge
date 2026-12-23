"""Tests for Root Cause Analyzer and Mod Conflict Analyzer."""

from __future__ import annotations

from bridge_companion.root_cause_analyzer import RootCauseAnalyzer, RootCauseReport
from bridge_companion.mod_conflict_analyzer import (
    ModConflictAnalyzer,
    MixinInjectionPoint,
    ConflictAnalysisReport,
)


def test_root_cause_analyzer_parses_exception():
    """Verify RootCauseAnalyzer accurately parses Java stacktrace and assigns CONFIRMED tier."""
    analyzer = RootCauseAnalyzer()
    stacktrace = """java.lang.NullPointerException: Cannot invoke "net.minecraft.item.ItemStack.getItem()" because "stack" is null
    at org.example.examplebridge.item.MilestoneItem.use(MilestoneItem.java:42)
    at net.minecraft.entity.player.PlayerEntity.useItem(PlayerEntity.java:1234)
    at net.minecraft.server.network.ServerPlayNetworkHandler.onPlayerInteractItem(ServerPlayNetworkHandler.java:567)
    """

    report = analyzer.analyze(raw_stacktrace=stacktrace)
    assert isinstance(report, RootCauseReport)
    assert report.overall_confidence == "CONFIRMED"
    assert "example_bridge" in report.involved_mods
    assert len(report.findings) >= 1

    exc_finding = report.findings[0]
    assert exc_finding.confidence == "CONFIRMED"
    assert "NullPointerException" in exc_finding.title
    assert "examplebridge" in exc_finding.description
    assert exc_finding.recommended_fix is not None


def test_root_cause_analyzer_parses_nested_caused_by():
    """Verify RootCauseAnalyzer extracts the deepest cause from wrapped Java exceptions."""
    analyzer = RootCauseAnalyzer()
    nested_stacktrace = """java.lang.RuntimeException: Error occurred during initialization of mod example_bridge
        at net.fabricmc.loader.impl.entrypoint.EntrypointUtils.invoke(EntrypointUtils.java:53)
        at net.fabricmc.loader.impl.game.minecraft.MinecraftGameProvider.launch(MinecraftGameProvider.java:470)
    Caused by: java.lang.IllegalStateException: Failed to register custom DataComponentType
        at org.example.examplebridge.registry.ModComponents.init(ModComponents.java:25)
        at org.example.examplebridge.ExampleBridgeMod.onInitialize(ExampleBridgeMod.java:18)
    """

    report = analyzer.analyze(raw_stacktrace=nested_stacktrace)
    assert report.overall_confidence == "CONFIRMED"
    assert "IllegalStateException" in report.findings[0].title
    assert "Failed to register custom DataComponentType" in report.findings[0].title
    assert "ModComponents.init" in report.findings[0].description


def test_root_cause_analyzer_correlates_logs_and_ticks():
    """Verify log and tick anomaly correlation."""
    analyzer = RootCauseAnalyzer()
    logs = [
        "[INFO] Mod initialized",
        "[ERROR] MixinTransformer failed for mixin.example.PlayerMixin",
    ]
    ticks = {"mean_mspt": 65.4, "tps": 14.8}

    report = analyzer.analyze(logs=logs, tick_diagnostics=ticks)
    assert report.overall_confidence == "CONFIRMED"

    categories = {f.category for f in report.findings}
    assert "MIXIN_CONFLICT" in categories
    assert "TICK_STALL" in categories


def test_mod_conflict_analyzer_detects_mixin_collisions():
    """Verify ModConflictAnalyzer identifies conflicting @Overwrite and @Redirect."""
    analyzer = ModConflictAnalyzer()
    injections = [
        MixinInjectionPoint(
            mod_id="mod_a",
            mixin_class="net.moda.mixins.PlayerMixin",
            target_class="net.minecraft.entity.player.PlayerEntity",
            target_method="tick()V",
            injection_type="Overwrite",
            at_point="HEAD",
        ),
        MixinInjectionPoint(
            mod_id="mod_b",
            mixin_class="net.modb.mixins.FastPlayerMixin",
            target_class="net.minecraft.entity.player.PlayerEntity",
            target_method="tick()V",
            injection_type="Overwrite",
            at_point="HEAD",
        ),
    ]

    report = analyzer.run_full_audit(injections=injections)
    assert isinstance(report, ConflictAnalysisReport)
    assert report.conflicts_found >= 1
    assert report.critical_count >= 1

    crit = report.conflicts[0]
    assert crit.conflict_type == "OVERWRITE_COLLISION"
    assert crit.severity == "CRITICAL"
    assert "mod_a" in crit.involved_mods
    assert "mod_b" in crit.involved_mods


def test_mod_conflict_analyzer_detects_duplicate_registry():
    """Verify ModConflictAnalyzer identifies duplicate identifier registrations."""
    analyzer = ModConflictAnalyzer()
    registry_ids = [
        "minecraft:diamond_sword",
        "custom_mod:magic_axe",
        "other_mod:magic_axe",  # different namespace ok
        "custom_mod:magic_axe",  # same id duplicate registration
    ]

    report = analyzer.analyze_registry_ids(registry_ids)
    assert len(report) == 1
    assert report[0].conflict_type == "REGISTRY_COLLISION"
    assert report[0].severity == "CRITICAL"
    assert report[0].target_element == "custom_mod:magic_axe"
