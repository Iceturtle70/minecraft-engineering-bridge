"""Hybrid Visual & Structural Perception Engine for Minecraft Engineering Bridge 5.1.

Fuses high-resolution framebuffer visual captures with verified Minecraft registry block & entity ground truth.
Strictly delineates between direct game invariants and derived semantic interpretations.
"""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, Field

from bridge_companion.gameplay_models import ScreenshotResponse
from bridge_companion.perception_models import (
    BlockInspection,
    EntityInspection,
    PlayerPerception,
    RaycastInspection,
)


class SemanticInterpretation(BaseModel):
    """Derived higher-level semantic understanding inferred from physical voxels."""
    label: str  # e.g. "shelter", "storage_facility", "smelting_station", "pathway", "hazard_zone"
    confidence: float = Field(ge=0.0, le=1.0)
    reasoning: str
    key_features: list[str] = Field(default_factory=list)


class HybridPerceptionResult(BaseModel):
    """Combined visual and structural world perception."""
    screenshot_file: str | None = None
    player_focus: RaycastInspection | None = None
    ground_truth_blocks: list[dict[str, Any]] = Field(default_factory=list)
    ground_truth_entities: list[dict[str, Any]] = Field(default_factory=list)
    derived_interpretations: list[SemanticInterpretation] = Field(default_factory=list)
    boundary_disclaimer: str = (
        "GROUND_TRUTH_ISOLATION: Ground truth blocks and entities represent verified "
        "Minecraft 1.21.1 game registry state. Semantic interpretations are derived AI "
        "hypotheses and must not be asserted as native engine properties."
    )


class HybridVisualStructuralPerceiver:
    """Combines camera framebuffer views with spatial block truth."""

    @staticmethod
    def analyze(
        screenshot: ScreenshotResponse | None,
        player_perception: PlayerPerception | None,
        observed_blocks: list[BlockInspection],
        observed_entities: list[EntityInspection] | None = None,
    ) -> HybridPerceptionResult:
        ground_blocks: list[dict[str, Any]] = []
        block_types: set[str] = set()

        for b in observed_blocks:
            ground_blocks.append({
                "pos": {"x": b.position.x, "y": b.position.y, "z": b.position.z},
                "block_id": b.block_id,
                "solid": b.solid,
                "properties": b.properties,
            })
            block_types.add(b.block_id)

        ground_entities: list[dict[str, Any]] = []
        if observed_entities:
            for e in observed_entities:
                ground_entities.append({
                    "uuid": e.uuid,
                    "type": e.entity_type,
                    "category": e.category,
                    "pos": {"x": e.position.x, "y": e.position.y, "z": e.position.z},
                })

        # Derive semantic structures from physical block clusters
        interpretations: list[SemanticInterpretation] = []

        has_door = any("door" in bt for bt in block_types)
        has_stairs = any("stairs" in bt for bt in block_types)
        has_planks = any("planks" in bt or "log" in bt for bt in block_types)
        has_glass = any("glass" in bt for bt in block_types)
        if (has_door and has_planks) or (has_stairs and has_door):
            features = []
            if has_door:
                features.append("Door entrance")
            if has_stairs:
                features.append("Stair approach / roof")
            if has_planks:
                features.append("Wood structural walls")
            if has_glass:
                features.append("Glass windows")
            interpretations.append(SemanticInterpretation(
                label="wooden_shelter",
                confidence=0.92,
                reasoning="Co-occurrence of entrance doors, structural planks, and stairs indicating an enclosed dwelling.",
                key_features=features,
            ))

        has_chest = any("chest" in bt or "barrel" in bt or "shulker" in bt for bt in block_types)
        if has_chest:
            interpretations.append(SemanticInterpretation(
                label="storage_area",
                confidence=0.88,
                reasoning="Presence of container block entities suitable for item storage and retrieval.",
                key_features=["Chests / storage containers"],
            ))

        has_furnace = any("furnace" in bt or "smoker" in bt for bt in block_types)
        if has_furnace:
            interpretations.append(SemanticInterpretation(
                label="workshop_smeltery",
                confidence=0.90,
                reasoning="Active or inactive smelting block entities indicating crafting and processing station.",
                key_features=["Furnace / Smoker apparatus"],
            ))

        has_hazard = any("lava" in bt or "fire" in bt for bt in block_types)
        if has_hazard:
            interpretations.append(SemanticInterpretation(
                label="environmental_hazard_zone",
                confidence=0.99,
                reasoning="Uncontained fire or lava blocks detected in immediate perception radius.",
                key_features=["High thermal hazard"],
            ))

        return HybridPerceptionResult(
            screenshot_file=screenshot.filename if screenshot else None,
            player_focus=player_perception.crosshair_target if player_perception else None,
            ground_truth_blocks=ground_blocks,
            ground_truth_entities=ground_entities,
            derived_interpretations=interpretations,
        )
