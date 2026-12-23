"""Diagnostics and tracing data models for Minecraft Engineering Bridge 4.0."""

from __future__ import annotations

from typing import Any, Dict, List, Optional
from pydantic import BaseModel, Field

from .perception_models import PerceptionMetadata


class BridgeEventRecord(BaseModel):
    event_id: int
    timestamp: int
    tick: int
    event_type: str
    affected_ids: List[str] = Field(default_factory=list)
    pos: Optional[Dict[str, float]] = None
    thread: str = "Client thread"
    correlation_id: Optional[str] = None
    provenance: str = "CLIENT_LOCAL"
    verification_status: str = "VERIFIED"


class EventQueryResponse(BaseModel):
    count: int
    events: List[BridgeEventRecord] = Field(default_factory=list)
    metadata: PerceptionMetadata


class PacketTraceRecord(BaseModel):
    trace_id: int
    timestamp: int
    tick: int
    direction: str
    packet_type: str
    size_bytes: int
    payload_summary: str
    channel: str = "minecraft"
    correlation_id: str = ""


class PacketQueryResponse(BaseModel):
    enabled: bool
    count: int
    packets: List[PacketTraceRecord] = Field(default_factory=list)
    metadata: PerceptionMetadata


class PacketConfigResponse(BaseModel):
    enabled: bool
    metadata: PerceptionMetadata


class TickTelemetryRecord(BaseModel):
    timestamp: int
    client_tick: int
    server_tick: int
    client_tick_duration_ms: float
    server_tick_mspt: float
    instantaneous_tps: float
    active_entities: int
    active_block_entities: int
    scheduled_ticks: int


class TickStats(BaseModel):
    mean_server_mspt: float
    min_server_mspt: float
    max_server_mspt: float
    p95_server_mspt: float
    estimated_tps: float
    mean_client_duration_ms: float
    sample_count: int


class TickDiagnosticsResponse(BaseModel):
    stats: TickStats
    history: List[TickTelemetryRecord] = Field(default_factory=list)
    metadata: PerceptionMetadata


class ModInteractionReport(BaseModel):
    trace_id: str
    action_name: str
    started_tick: int
    ended_tick: int
    duration_ms: float
    target_block: Optional[str] = None
    held_item: Optional[str] = None
    hypothesis: str = ""
    verification_status: str = "VERIFIED"
    involved_mods: List[str] = Field(default_factory=list)
    metadata: PerceptionMetadata
