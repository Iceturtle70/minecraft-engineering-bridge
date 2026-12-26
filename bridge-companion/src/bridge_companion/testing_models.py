"""Deterministic Automated Test Harness & Temporal Snapshot models for Bridge 5.1."""

from __future__ import annotations

from pydantic import BaseModel, Field

from .perception_models import (
    ContainerSlot,
    EntityInspection,
    PerceptionMetadata,
    PlayerPerception,
)


class FixtureBlockSpec(BaseModel):
    x: int
    y: int
    z: int
    block_id: str
    properties: dict[str, str] = Field(default_factory=dict)


class FixtureItemSpec(BaseModel):
    slot: int
    item_id: str
    count: int = 1
    components: dict[str, str] = Field(default_factory=dict)


class FixtureEntitySpec(BaseModel):
    entity_type: str
    x: float
    y: float
    z: float
    nbt_or_custom_name: str | None = None


class TestFixtureSetupRequest(BaseModel):
    __test__ = False
    fixture_id: str
    player_health: float | None = None
    player_hunger: int | None = None
    clear_inventory: bool | None = None
    items: list[FixtureItemSpec] = Field(default_factory=list)
    equipment: dict[str, str] = Field(default_factory=dict)
    blocks: list[FixtureBlockSpec] = Field(default_factory=list)
    entities: list[FixtureEntitySpec] = Field(default_factory=list)


class TestFixtureResult(BaseModel):
    __test__ = False
    fixture_id: str
    applied: bool
    message: str
    spawned_entity_uuids: list[str] = Field(default_factory=list)
    modified_block_positions: list[dict[str, float]] = Field(default_factory=list)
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
    tolerance: float | None = None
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
    player: PlayerPerception | None = None
    active_screen_title: str | None = None
    inventory: list[ContainerSlot] = Field(default_factory=list)
    nearby_entities: list[EntityInspection] = Field(default_factory=list)
    extra_metrics: dict[str, str] = Field(default_factory=dict)
    metadata: PerceptionMetadata


class TemporalHistoryResponse(BaseModel):
    timeline_id: str
    start_tick: int
    end_tick: int
    snapshots_count: int
    snapshots: list[TemporalStateSnapshot] = Field(default_factory=list)
    deltas: list[dict[str, str]] = Field(default_factory=list)
    metadata: PerceptionMetadata
