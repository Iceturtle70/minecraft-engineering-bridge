"""Diagnostics and tracing data models for Minecraft Engineering Bridge 5.1."""

from __future__ import annotations

from pydantic import BaseModel, Field

from .perception_models import PerceptionMetadata


class BridgeEventRecord(BaseModel):
    event_id: int
    timestamp: int
    tick: int
    event_type: str
    affected_ids: list[str] = Field(default_factory=list)
    pos: dict[str, float] | None = None
    thread: str = "Client thread"
    correlation_id: str | None = None
    provenance: str = "CLIENT_LOCAL"
    verification_status: str = "VERIFIED"


class EventQueryResponse(BaseModel):
    count: int
    events: list[BridgeEventRecord] = Field(default_factory=list)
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
    packets: list[PacketTraceRecord] = Field(default_factory=list)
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
    history: list[TickTelemetryRecord] = Field(default_factory=list)
    metadata: PerceptionMetadata


class ModInteractionReport(BaseModel):
    trace_id: str
    action_name: str
    started_tick: int
    ended_tick: int
    duration_ms: float
    target_block: str | None = None
    held_item: str | None = None
    hypothesis: str = ""
    verification_status: str = "VERIFIED"
    involved_mods: list[str] = Field(default_factory=list)
    metadata: PerceptionMetadata
