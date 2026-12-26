"""Data models for World Perception & Spatial Intelligence Engine (Bridge 5.1)."""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, Field


class PerceptionMetadata(BaseModel):
    """Metadata describing status and provenance of perception observations."""
    status: str = "VERIFIED"  # VERIFIED, NOT_LOADED, NOT_ACCESSIBLE, NOT_SUPPORTED, STALE, ERROR
    timestamp: int = 0
    dimension: str = "minecraft:overworld"
    provenance: str = "CLIENT_LOCAL"  # CLIENT_LOCAL, SERVER_INTEGRATED, CLIENT_SCREEN_SYNC, MOCK
    message: str | None = None


class Position3D(BaseModel):
    """3D floating point coordinates."""
    x: float
    y: float
    z: float


class BoundingBox(BaseModel):
    """Axis-aligned 3D bounding box."""
    min_x: float
    min_y: float
    min_z: float
    max_x: float
    max_y: float
    max_z: float


class FluidState(BaseModel):
    """Fluid condition at voxel."""
    fluid_id: str = "minecraft:empty"
    level: int = 0
    is_still: bool = False
    empty: bool = True


class ChunkLocation(BaseModel):
    """Chunk coordinates and loading state."""
    chunk_x: int
    chunk_z: int
    loaded: bool = True


class BlockInspection(BaseModel):
    """Complete, verified inspection of a Minecraft block."""
    position: Position3D
    block_id: str
    namespace: str = "minecraft"
    properties: dict[str, str] = Field(default_factory=dict)
    solid: bool = False
    transparent: bool = False
    air: bool = False
    liquid: bool = False
    replaceable: bool = False
    flammable: bool = False
    requires_tool: bool = False
    hardness: float = 0.0
    light_level: int = 0
    block_light: int = 0
    sky_light: int = 0
    collision_boxes: list[BoundingBox] = Field(default_factory=list)
    outline_boxes: list[BoundingBox] = Field(default_factory=list)
    fluid_state: FluidState = Field(default_factory=FluidState)
    block_entity_type: str | None = None
    harvestable: bool = False
    effective_tool: str | None = None
    chunk_location: ChunkLocation = Field(default_factory=lambda: ChunkLocation(chunk_x=0, chunk_z=0, loaded=True))
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class ContainerSlot(BaseModel):
    """Single slot inside container inventory."""
    slot: int
    item_id: str
    count: int = 0
    max_count: int = 64
    custom_name: str | None = None


class ContainerInspection(BaseModel):
    """Inspection of container block entity."""
    position: Position3D
    block_entity_type: str
    custom_name: str | None = None
    size: int = 0
    slots: list[ContainerSlot] = Field(default_factory=list)
    cook_time: int | None = None
    cook_time_total: int | None = None
    burn_time: int | None = None
    fuel_time: int | None = None
    energy_stored: float | None = None
    energy_max: float | None = None
    storage_source: str | None = None
    storage_side: str | None = None
    nbt_snbt: str | None = None
    nbt: dict[str, Any] | None = None
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class EntityItemData(BaseModel):
    item_id: str
    count: int = 1


class EntityInspection(BaseModel):
    """Complete observation of an entity."""
    uuid: str
    entity_type: str
    category: str = "OTHER"
    custom_name: str | None = None
    position: Position3D
    velocity: Position3D = Field(default_factory=lambda: Position3D(x=0.0, y=0.0, z=0.0))
    rotation: dict[str, float] = Field(default_factory=dict)
    head_yaw: float = 0.0
    bounding_box: BoundingBox | None = None
    width: float = 0.6
    height: float = 1.8
    on_ground: bool = True
    in_water: bool = False
    in_lava: bool = False
    glowing: bool = False
    invisible: bool = False
    is_sneaking: bool = False
    is_sprinting: bool = False
    is_alive: bool = True
    health: float | None = None
    max_health: float | None = None
    absorption: float | None = None
    air: int | None = None
    distance_to_player: float = 0.0
    line_of_sight_to_player: bool = False
    reachable_by_player: bool = False
    main_hand: EntityItemData | None = None
    off_hand: EntityItemData | None = None
    dropped_item: EntityItemData | None = None
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class RaycastInspection(BaseModel):
    """Spatial raycast result."""
    hit_type: str = "MISS"  # BLOCK, ENTITY, MISS
    distance: float = 0.0
    hit_pos: Position3D | None = None
    hit_face: str | None = None
    block_pos: Position3D | None = None
    inside_block: bool = False
    block: BlockInspection | None = None
    entity: EntityInspection | None = None
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class PlayerPerception(BaseModel):
    """Full spatial awareness of player."""
    position: Position3D
    eye_position: Position3D
    camera_position: Position3D
    rotation: dict[str, float]
    look_vector: Position3D
    width: float = 0.6
    height: float = 1.8
    interaction_reach: float = 4.5
    attack_reach: float = 3.0
    on_ground: bool = True
    in_water: bool = False
    in_lava: bool = False
    is_submerged: bool = False
    is_climbing: bool = False
    is_gliding: bool = False
    is_swimming: bool = False
    is_flying: bool = False
    has_horizontal_collision: bool = False
    has_vertical_collision: bool = False
    velocity: Position3D
    horizontal_speed: float = 0.0
    vertical_speed: float = 0.0
    crosshair_target: RaycastInspection | None = None
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class NavigationNode(BaseModel):
    position: Position3D
    walkable: bool
    hazard: bool = False
    hazard_type: str = "NONE"
    solid_floor: bool = True
    clearance_height: float = 2.0
    is_stair: bool = False
    is_door: bool = False
    is_water: bool = False


class NavigationPath(BaseModel):
    start: Position3D
    destination: Position3D
    path_found: bool
    total_distance: float = 0.0
    requires_jump: bool = False
    requires_climb: bool = False
    requires_swim: bool = False
    node_count: int = 0
    waypoints: list[Position3D] = Field(default_factory=list)
    hazard_warnings: list[str] = Field(default_factory=list)
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class RegionScanResponse(BaseModel):
    total_scanned: int = 0
    returned_count: int = 0
    truncated: bool = False
    has_more: bool = False
    next_offset: int = 0
    blocks: list[BlockInspection] = Field(default_factory=list)
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class BlockSearchResponse(BaseModel):
    total_found: int = 0
    matches: list[BlockInspection] = Field(default_factory=list)
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class BlockWatchResponse(BaseModel):
    x: int
    y: int
    z: int
    has_changed: bool
    previous_block_id: str | None = None
    current_block_id: str | None = None
    current_block: BlockInspection | None = None
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class EntityScanResponse(BaseModel):
    total_found: int = 0
    entities: list[EntityInspection] = Field(default_factory=list)
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class EntityTrackResponse(BaseModel):
    uuid: str
    tracked: bool
    is_alive: bool = True
    position: Position3D | None = None
    velocity: Position3D | None = None
    distance_to_player: float = 0.0
    entity: EntityInspection | None = None
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class SpatialQueryResponse(BaseModel):
    origin: Position3D
    radius: int
    solid_count: int = 0
    air_count: int = 0
    hazard_count: int = 0
    nodes: list[NavigationNode] = Field(default_factory=list)
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class ObservationSnapshot(BaseModel):
    snapshot_id: str
    timestamp: int
    dimension: str
    bounding_box: BoundingBox
    block_count: int
    entity_count: int
    content_hash: str
    blocks: list[BlockInspection] = Field(default_factory=list)
    entities: list[EntityInspection] = Field(default_factory=list)
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class ObservationDiff(BaseModel):
    base_snapshot_id: str
    target_snapshot_id: str
    timestamp: int
    added_blocks_count: int = 0
    removed_blocks_count: int = 0
    modified_blocks_count: int = 0
    changed_blocks: list[BlockInspection] = Field(default_factory=list)
    added_entities_count: int = 0
    removed_entities_count: int = 0
    metadata: PerceptionMetadata = Field(default_factory=PerceptionMetadata)


class WorldCheckpointSummary(BaseModel):
    status: str = "OK"
    success: bool = True
    checkpoint_id: str = ""
    min_pos: Position3D | None = None
    max_pos: Position3D | None = None
    block_count: int = 0
    block_entity_count: int = 0
    includes_player: bool = True
    created_tick: int = 0
    timestamp_ms: int = 0
    error: str | None = None


class WorldRollbackResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    checkpoint_id: str = ""
    restored_blocks: int = 0
    restored_block_entities: int = 0
    restored_player: bool = False
    removed_entities: int = 0
    duration_ms: int = 0
    error: str | None = None
