"""Deterministic Automated Test Harness & Temporal Snapshot models for Bridge 4.0."""

from __future__ import annotations

from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field

from .perception_models import (
    PerceptionMetadata,
    Position3D,
    PlayerPerception,
    ContainerSlot,
    EntityInspection,
)


class FixtureBlockSpec(BaseModel):
    x: int
    y: int
    z: int
    block_id: str
    properties: Dict[str, str] = Field(default_factory=dict)


class FixtureItemSpec(BaseModel):
    slot: int
    item_id: str
    count: int = 1
    components: Dict[str, str] = Field(default_factory=dict)


class FixtureEntitySpec(BaseModel):
    entity_type: str
    x: float
    y: float
    z: float
    nbt_or_custom_name: Optional[str] = None


class TestFixtureSetupRequest(BaseModel):
    __test__ = False
    fixture_id: str
    player_health: Optional[float] = None
    player_hunger: Optional[int] = None
    clear_inventory: Optional[bool] = None
    items: List[FixtureItemSpec] = Field(default_factory=list)
    equipment: Dict[str, str] = Field(default_factory=dict)
    blocks: List[FixtureBlockSpec] = Field(default_factory=list)
    entities: List[FixtureEntitySpec] = Field(default_factory=list)


class TestFixtureResult(BaseModel):
    __test__ = False
    fixture_id: str
    applied: bool
    message: str
    spawned_entity_uuids: List[str] = Field(default_factory=list)
    modified_block_positions: List[Dict[str, float]] = Field(default_factory=list)
    metadata: PerceptionMetadata


class TestFixtureCleanupRequest(BaseModel):
    __test__ = False
    fixture_id: str
    despawn_entities: bool = True
    restore_blocks: bool = True
    clear_inventory: bool = True


class AssertionRequest(BaseModel):
    assertion_type: str = "STATE"
    target: str
    expected_value: str
    comparison_op: str = "EQUALS"
    tolerance: Optional[float] = None
    timeout_ticks: int = 20


class AssertionResult(BaseModel):
    assertion_type: str
    target: str
    passed: bool
    actual_value: str
    expected_value: str
    comparison_op: str
    message: str
    evaluated_tick: int
    metadata: PerceptionMetadata


class TemporalStateSnapshot(BaseModel):
    snapshot_id: str
    timestamp: int
    tick: int
    player: Optional[PlayerPerception] = None
    active_screen_title: Optional[str] = None
    inventory: List[ContainerSlot] = Field(default_factory=list)
    nearby_entities: List[EntityInspection] = Field(default_factory=list)
    extra_metrics: Dict[str, str] = Field(default_factory=dict)
    metadata: PerceptionMetadata


class TemporalHistoryResponse(BaseModel):
    timeline_id: str
    start_tick: int
    end_tick: int
    snapshots_count: int
    snapshots: List[TemporalStateSnapshot] = Field(default_factory=list)
    deltas: List[Dict[str, str]] = Field(default_factory=list)
    metadata: PerceptionMetadata
