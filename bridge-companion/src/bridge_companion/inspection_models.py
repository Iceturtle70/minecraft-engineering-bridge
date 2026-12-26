"""Universal Data Component & Registry Inspection models for Minecraft Engineering Bridge 5.1."""

from __future__ import annotations

from pydantic import BaseModel, Field

from .perception_models import PerceptionMetadata


class DataComponentSummary(BaseModel):
    type: str
    value: str
    properties: dict[str, str] = Field(default_factory=dict)


class ItemStackInspectionSummary(BaseModel):
    item_id: str
    count: int
    max_count: int
    damage: int | None = None
    max_damage: int | None = None
    custom_name: str | None = None
    unbreakable: bool = False
    rarity: str = "COMMON"
    is_food: bool = False
    lore: list[str] = Field(default_factory=list)
    components: list[DataComponentSummary] = Field(default_factory=list)
    enchantments: dict[str, int] = Field(default_factory=dict)
    metadata: PerceptionMetadata


class ItemStackDiffSummary(BaseModel):
    identical: bool
    count_delta: int
    damage_delta: int
    components_added: list[str] = Field(default_factory=list)
    components_removed: list[str] = Field(default_factory=list)
    components_modified: list[str] = Field(default_factory=list)
    metadata: PerceptionMetadata


class RegistryEntrySummary(BaseModel):
    id: str
    namespace: str
    is_default: bool = False
    tags: list[str] = Field(default_factory=list)


class RegistryInspectionResponse(BaseModel):
    registry_id: str
    total_count: int
    offset: int
    limit: int
    has_more: bool
    entries: list[RegistryEntrySummary] = Field(default_factory=list)
    metadata: PerceptionMetadata


class TagInspectionResponse(BaseModel):
    registry_id: str
    tag_id: str
    total_entries: int
    entries: list[str] = Field(default_factory=list)
    metadata: PerceptionMetadata
