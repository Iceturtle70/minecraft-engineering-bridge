"""Universal Data Component & Registry Inspection models for Minecraft Engineering Bridge 4.0."""

from __future__ import annotations

from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field

from .perception_models import PerceptionMetadata


class DataComponentSummary(BaseModel):
    type: str
    value: str
    properties: Dict[str, str] = Field(default_factory=dict)


class ItemStackInspectionSummary(BaseModel):
    item_id: str
    count: int
    max_count: int
    damage: Optional[int] = None
    max_damage: Optional[int] = None
    custom_name: Optional[str] = None
    unbreakable: bool = False
    rarity: str = "COMMON"
    is_food: bool = False
    lore: List[str] = Field(default_factory=list)
    components: List[DataComponentSummary] = Field(default_factory=list)
    enchantments: Dict[str, int] = Field(default_factory=dict)
    metadata: PerceptionMetadata


class ItemStackDiffSummary(BaseModel):
    identical: bool
    count_delta: int
    damage_delta: int
    components_added: List[str] = Field(default_factory=list)
    components_removed: List[str] = Field(default_factory=list)
    components_modified: List[str] = Field(default_factory=list)
    metadata: PerceptionMetadata


class RegistryEntrySummary(BaseModel):
    id: str
    namespace: str
    is_default: bool = False
    tags: List[str] = Field(default_factory=list)


class RegistryInspectionResponse(BaseModel):
    registry_id: str
    total_count: int
    offset: int
    limit: int
    has_more: bool
    entries: List[RegistryEntrySummary] = Field(default_factory=list)
    metadata: PerceptionMetadata


class TagInspectionResponse(BaseModel):
    registry_id: str
    tag_id: str
    total_entries: int
    entries: List[str] = Field(default_factory=list)
    metadata: PerceptionMetadata
