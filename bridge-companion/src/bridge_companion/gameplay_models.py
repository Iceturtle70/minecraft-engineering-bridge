"""Data models for Autonomous Gameplay and Player Control API."""

from __future__ import annotations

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
    in_game: bool
    player: PlayerSummary | None = None
    world: WorldSummary | None = None


class GameplayActionResponse(BaseModel):
    adapter_type: str = "UNKNOWN"
    is_live: bool = False
    status: str = "OK"
    success: bool = True
    action: str = ""
    message: str | None = None
    error: str | None = None


class ScreenshotResponse(BaseModel):
    status: str = "OK"
    success: bool = True
    filename: str | None = None
    path: str | None = None
    width: int = 0
    height: int = 0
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


class GuiState(BaseModel):
    has_active_screen: bool = False
    screen_class: str | None = None
    screen_title: str | None = None
    slot_count: int = 0
    slots: list[GuiSlot] = Field(default_factory=list)
    widgets: list[GuiWidget] = Field(default_factory=list)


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
