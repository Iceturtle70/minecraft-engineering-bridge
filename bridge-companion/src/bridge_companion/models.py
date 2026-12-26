"""Data models for Minecraft Engineering Bridge v1 API.

All models strictly conform to the Phase I/III Architecture & API Specification.
"""

from __future__ import annotations

from enum import StrEnum
from typing import Any

from pydantic import BaseModel, Field


class VerificationStatus(StrEnum):
    """Integrity and verification status for every exposed state field."""

    VERIFIED = "VERIFIED"
    ESTIMATED = "ESTIMATED"
    UNAVAILABLE = "UNAVAILABLE"
    UNSUPPORTED = "UNSUPPORTED"
    ERROR = "ERROR"


class HealthResponse(BaseModel):
    """Response returned by GET /api/v1/health."""

    status: str = Field(description="Operational health indicator, e.g. UP")
    bridge_version: str = Field(description="Version of the Bridge Mod")
    minecraft_version: str = Field(description="Detected Minecraft version")
    jvm_uptime_ms: int = Field(description="Uptime of the client JVM in milliseconds")


class MinecraftStatus(BaseModel):
    """Minecraft client execution state."""

    version: str
    loader: str
    in_game: bool
    world_name: str | None = None
    dimension: str | None = None
    is_paused: bool = False
    current_screen: str | None = None
    window_width: int = 1920
    window_height: int = 1080
    current_fps: int = 0
    total_frames_recorded: int = 0
    status: VerificationStatus = VerificationStatus.VERIFIED


class JvmStatus(BaseModel):
    """JVM runtime and memory status."""

    java_version: str
    vendor: str
    heap_used_mb: int
    heap_total_mb: int
    heap_max_mb: int
    gc_count: int
    gc_time_ms: int
    status: VerificationStatus = VerificationStatus.VERIFIED


class GraphicsStatus(BaseModel):
    """Core Minecraft graphics settings."""

    render_distance: int
    simulation_distance: int
    vsync: bool
    max_fps: int
    graphics_mode: str
    ao: int = 1
    particles: int = 1
    status: VerificationStatus = VerificationStatus.VERIFIED


class ShadersStatus(BaseModel):
    """Iris Shader status."""

    installed: bool
    active: bool
    current_pack: str | None = None
    available_packs: list[str] = Field(default_factory=list)
    status: VerificationStatus = VerificationStatus.VERIFIED


class VoxyStatus(BaseModel):
    """Voxy LOD renderer status."""

    installed: bool
    active: bool
    lod_distance: float | None = None
    status: VerificationStatus = VerificationStatus.VERIFIED


class BridgeConnectionStatus(BaseModel):
    """Internal Bridge Mod connection and benchmark status."""

    client_port: int
    active_benchmark: bool
    recent_logs_count: int = 0
    status: VerificationStatus = VerificationStatus.VERIFIED


class StatusResponse(BaseModel):
    """Complete live state returned by GET /api/v1/status."""

    timestamp_epoch_ms: int
    minecraft: MinecraftStatus
    jvm: JvmStatus
    graphics: GraphicsStatus
    shaders: ShadersStatus
    voxy: VoxyStatus
    bridge_connection: BridgeConnectionStatus


class ModEntry(BaseModel):
    """Metadata of an individual loaded mod."""

    id: str
    name: str
    version: str
    description: str
    environment: str
    authors: list[str] = Field(default_factory=list)


class ModsResponse(BaseModel):
    """Response returned by GET /api/v1/mods."""

    total: int
    mods: list[ModEntry]
    status: VerificationStatus = VerificationStatus.VERIFIED


class FrametimesResponse(BaseModel):
    """Raw frametime telemetry returned by GET /api/v1/telemetry/frametimes."""

    count: int
    dropped_frames: int
    frametimes_ns: list[int]
    status: VerificationStatus = VerificationStatus.VERIFIED


class GraphicsUpdateRequest(BaseModel):
    """Approved graphics setting modifications (Level 2 permission required)."""

    command_id: str | None = None
    render_distance: int | None = Field(None, ge=2, le=32)
    simulation_distance: int | None = Field(None, ge=5, le=32)
    vsync: bool | None = None
    max_fps: int | None = Field(None, ge=0, le=260)
    graphics_mode: str | None = None
    shader_enabled: bool | None = None
    shader_pack: str | None = None


class CommandResponse(BaseModel):
    """Standard response for state modifications."""

    command_id: str
    success: bool
    applied_changes: dict[str, Any] = Field(default_factory=dict)
    snapshot_id: str | None = None
    stabilization_wait_ms: int = 0
    error: str | None = None


class WorldEntry(BaseModel):
    """Metadata of a discovered local world or save."""

    name: str
    display_name: str
    last_played_epoch_ms: int
    version: str
    requires_conversion: bool = False


class WorldsResponse(BaseModel):
    """Response returned by GET /api/v1/worlds."""

    total: int
    worlds: list[WorldEntry]
    current_world: str | None = None
    in_world: bool = False
    is_ready: bool = False
    status: VerificationStatus = VerificationStatus.VERIFIED


class WorldJoinRequest(BaseModel):
    """Request to join a singleplayer world or connect to a multiplayer server."""

    world_name: str | None = None
    server_address: str | None = None


class WorldActionResponse(BaseModel):
    """Response returned by /api/v1/world/join and /api/v1/world/leave."""

    success: bool
    action: str
    target: str | None = None
    previous_world: str | None = None
    status: str
    in_world: bool = False
    is_ready: bool = False
    error: str | None = None
