"""Data models for Autonomous Gameplay and Player Control API."""

from __future__ import annotations

from typing import Any

from pydantic import BaseModel, Field


class Position3D(BaseModel):
    x: float
    y: float
    z: float


class Rotation2D(BaseModel):
    yaw: float
    pitch: float


class MovementStates(BaseModel):
    sprinting: bool = False
    sneaking: bool = False
    jumping: bool = False
    fall_flying: bool = False
    in_water: bool = False
    submerged: bool = False


class StatusEffect(BaseModel):
    id: str
    amplifier: int
    duration_ticks: int
    duration_seconds: float


class ItemStack(BaseModel):
    item_id: str
    count: int = 0
    custom_name: str | None = None
    lore: list[str] = Field(default_factory=list)
    glint: bool = False
    enchantments: dict[str, int] = Field(default_factory=dict)
    components_snbt: str | None = None


class AccessorySlot(BaseModel):
    provider: str
    slot_name: str
    index: int
    item: ItemStack


class Inventory(BaseModel):
    selected_slot: int = 0
    main_hand: ItemStack = Field(default_factory=lambda: ItemStack(item_id="minecraft:air", count=0))
    off_hand: ItemStack = Field(default_factory=lambda: ItemStack(item_id="minecraft:air", count=0))
    armor: dict[str, ItemStack] = Field(default_factory=dict)
    accessories: list[AccessorySlot] = Field(default_factory=list)
    main_inventory: list[ItemStack] = Field(default_factory=list)
    rev: int | None = None
    unchanged: bool = False


class PlayerSummary(BaseModel):
    name: str | None = None
    uuid: str | None = None
    health: float = 20.0
    max_health: float = 20.0
    food_level: int = 20
    saturation: float = 5.0
    position: Position3D = Field(default_factory=lambda: Position3D(x=0.0, y=0.0, z=0.0))
    rotation: Rotation2D = Field(default_factory=lambda: Rotation2D(yaw=0.0, pitch=0.0))
    velocity: Position3D = Field(default_factory=lambda: Position3D(x=0.0, y=0.0, z=0.0))
    states: MovementStates = Field(default_factory=MovementStates)
    active_effects: list[StatusEffect] = Field(default_factory=list)
    inventory: Inventory = Field(default_factory=Inventory)


class WorldSummary(BaseModel):
    name: str | None = None
    dimension: str | None = None
    is_paused: bool = False
    current_screen: str | None = None


class PlayerStateResponse(BaseModel):
    adapter_type: str = "UNKNOWN"
    is_live: bool = False
    in_game: bool = True
    player: PlayerSummary | None = None
    world: WorldSummary | None = None
    rev: int | None = None
    unchanged: bool = False


class GameplayActionResponse(BaseModel):
    adapter_type: str = "UNKNOWN"
    is_live: bool = False
    status: str = "OK"
    success: bool = True
    action: str = ""
    message: str | None = None
    error: str | None = None
    feedback: list[str] = Field(default_factory=list)
    command_success: bool | None = None
    command_result: int | None = None
    action_result: str | None = None
    handled: bool | None = None
    screen_before: str | None = None
    screen_after: str | None = None
    live_errors: list[dict[str, Any]] = Field(default_factory=list)


class CommandExecutionResult(BaseModel):
    index: int
    command: str
    success: bool = True
    result_value: int = 0
    feedback: list[str] = Field(default_factory=list)


class CommandBatchResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    adapter_type: str = "UNKNOWN"
    is_live: bool = False
    total: int = 0
    succeeded: int = 0
    failed: int = 0
    stopped_early: bool = False
    duration_ms: int = 0
    error: str | None = None
    results: list[CommandExecutionResult] = Field(default_factory=list)


class ScreenshotResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    filename: str | None = None
    path: str | None = None
    width: int = 0
    height: int = 0
    original_width: int = 0
    original_height: int = 0
    cropped: bool = False
    annotated: bool = False
    scale_factor: float = 1.0
    legend: dict[str, str] = Field(default_factory=dict)
    timestamp: int = 0
    error: str | None = None


class EmergencyStopResponse(BaseModel):
    status: str = "OK"
    emergency_stop: bool = True
    message: str = ""


class GuiSlot(BaseModel):
    slot_id: int
    x: int
    y: int
    item: ItemStack


class GuiWidget(BaseModel):
    index: int
    type: str
    text: str
    x: int
    y: int
    width: int
    height: int
    active: bool
    visible: bool
    tooltip: str | None = None
    depth: int = 0


class GuiState(BaseModel):
    has_active_screen: bool = False
    screen_class: str | None = None
    screen_type: str | None = None
    screen_title: str | None = None
    screen_width: int = 0
    screen_height: int = 0
    gui_left: int | None = None
    gui_top: int | None = None
    background_width: int | None = None
    background_height: int | None = None
    slot_count: int = 0
    slots: list[GuiSlot] = Field(default_factory=list)
    widgets: list[GuiWidget] = Field(default_factory=list)
    rev: int | None = None
    unchanged: bool = False


class GuiActResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    action: str = "GUI_ACT"
    adapter_type: str = "UNKNOWN"
    is_live: bool = False
    selector: str | None = None
    matched_kind: str | None = None
    matched_x: float = 0.0
    matched_y: float = 0.0
    handled: bool = False
    screen_before: str | None = None
    screen_after: str | None = None
    screen_type_after: str | None = None
    tooltip_before: str | None = None
    tooltip_after: str | None = None
    slot_deltas: list[dict[str, Any]] = Field(default_factory=list)
    live_errors: list[dict[str, Any]] = Field(default_factory=list)
    error: str | None = None


class PipelineStepResult(BaseModel):
    index: int = 0
    op: str = ""
    success: bool = True
    duration_ms: int = 0
    data: dict[str, Any] = Field(default_factory=dict)
    error: str | None = None


class PipelineResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    adapter_type: str = "UNKNOWN"
    is_live: bool = False
    total: int = 0
    executed: int = 0
    succeeded: int = 0
    failed: int = 0
    stopped_early: bool = False
    duration_ms: int = 0
    checkpoint_id: str | None = None
    rollback: dict[str, Any] | None = None
    saved: dict[str, Any] = Field(default_factory=dict)
    results: list[PipelineStepResult] = Field(default_factory=list)
    live_errors: list[dict[str, Any]] = Field(default_factory=list)
    error: str | None = None


class TickControlResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    action: str = "STATUS"
    frozen: bool = False
    stepping: bool = False
    sprinting: bool = False
    tick_rate: float = 20.0
    world_time: int = 0
    ticks_advanced: int = 0
    message: str | None = None
    error: str | None = None


class AppliedMixinInfo(BaseModel):
    mixin_class: str
    mixin_name: str = ""
    config_name: str = ""
    owner_mod_id: str = ""
    priority: int = 1000
    phase: str = "DEFAULT"
    targets: list[str] = Field(default_factory=list)


class MixinInspectionResponse(BaseModel):
    target_class: str
    resolved_internal_name: str = ""
    count: int = 0
    mixins: list[AppliedMixinInfo] = Field(default_factory=list)
    error: str | None = None


class CapturedLiveError(BaseModel):
    id: int
    timestamp_ms: int = 0
    level: str = "ERROR"
    logger: str = ""
    exception_class: str = ""
    message: str = ""
    top_frames: list[str] = Field(default_factory=list)
    count: int = 1


class LiveErrorsResponse(BaseModel):
    count: int = 0
    latest_id: int = 0
    errors: list[CapturedLiveError] = Field(default_factory=list)


class TargetInfo(BaseModel):
    target_type: str = "MISS"
    block_pos: Position3D | None = None
    block_id: str | None = None
    block_face: str | None = None
    entity_uuid: str | None = None
    entity_type: str | None = None
    entity_name: str | None = None
    distance: float = 0.0


class CapabilityModel(BaseModel):
    id: str
    name: str
    category: str
    description: str
    parameters: list[str] = Field(default_factory=list)
    security_level: str
    minecraft_version: str
    status: str


class CapabilitiesResponse(BaseModel):
    status: str = "OK"
    total: int = 0
    capabilities: list[CapabilityModel] = Field(default_factory=list)


class ChatMessage(BaseModel):
    timestamp: int
    type: str = "GAME"
    sender: str | None = None
    content: str


class ChatResponse(BaseModel):
    adapter_type: str = "UNKNOWN"
    is_live: bool = False
    count: int = 0
    messages: list[ChatMessage] = Field(default_factory=list)


class KeyInputRequest(BaseModel):
    key_code: int = 0
    key_name: str | None = None
    duration_ms: int = 100
    allow_mutations: bool = True


class PlayerDamageRequest(BaseModel):
    amount: float = 1.0
    damage_type: str = "generic"
    allow_mutations: bool = True


class PlayerHealthRequest(BaseModel):
    health: float = 20.0
    allow_mutations: bool = True


