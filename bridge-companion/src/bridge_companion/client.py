"""High-level HTTP client for communicating with Minecraft Engineering Bridge Mod."""

from __future__ import annotations

import logging
import threading
import time
from typing import TYPE_CHECKING, Any, Self

if TYPE_CHECKING:
    from types import TracebackType

    from bridge_companion.bridge_doctor import DoctorReport, RepairReport
    from bridge_companion.mod_conflict_analyzer import (
        ConflictAnalysisReport,
        MixinInjectionPoint,
    )
    from bridge_companion.record_replay import (
        RecordedAction,
        ReplayReport,
        ScenarioRecording,
    )
    from bridge_companion.regression_finder import (
        PerformanceProfile,
        RegressionAnalysisReport,
    )
    from bridge_companion.root_cause_analyzer import RootCauseReport
    from bridge_companion.smart_test_generator import TestGenerationReport

import httpx

from bridge_companion.diagnostics_models import (
    EventQueryResponse,
    ModInteractionReport,
    PacketConfigResponse,
    PacketQueryResponse,
    TickDiagnosticsResponse,
)
from bridge_companion.gameplay_models import (
    CapabilitiesResponse,
    ChatResponse,
    CommandBatchResponse,
    CommandExecutionResult,
    EmergencyStopResponse,
    GameplayActionResponse,
    GuiActResponse,
    GuiState,
    Inventory,
    LiveErrorsResponse,
    MixinInspectionResponse,
    PipelineResponse,
    PlayerStateResponse,
    ScreenshotResponse,
    TargetInfo,
    TickControlResponse,
)
from bridge_companion.inspection_models import (
    ItemStackDiffSummary,
    ItemStackInspectionSummary,
    RegistryInspectionResponse,
    TagInspectionResponse,
)
from bridge_companion.models import (
    CommandResponse,
    FrametimesResponse,
    GraphicsUpdateRequest,
    HealthResponse,
    ModsResponse,
    StatusResponse,
    WorldActionResponse,
    WorldJoinRequest,
    WorldsResponse,
)
from bridge_companion.perception_models import (
    BlockInspection,
    BlockSearchResponse,
    BlockWatchResponse,
    ContainerInspection,
    EntityInspection,
    EntityScanResponse,
    EntityTrackResponse,
    NavigationPath,
    ObservationDiff,
    ObservationSnapshot,
    PlayerPerception,
    RaycastInspection,
    RegionScanResponse,
    SpatialQueryResponse,
    WorldCheckpointSummary,
    WorldRollbackResponse,
)
from bridge_companion.studio_models import (
    StudioImageDiffResponse,
    StudioPackReloadResponse,
    StudioPacksResponse,
    StudioShaderReloadResponse,
    StudioShaderStatusResponse,
)
from bridge_companion.testing_models import (
    AssertionRequest,
    AssertionResult,
    TemporalHistoryResponse,
    TemporalStateSnapshot,
    TestFixtureCleanupRequest,
    TestFixtureResult,
    TestFixtureSetupRequest,
)

logger = logging.getLogger("BridgeClient")


class BridgeClientError(Exception):
    """Base exception for Bridge communication errors."""


class BridgeAuthenticationError(BridgeClientError):
    """Raised when authentication fails (HTTP 401)."""


class BridgeClient:
    """Synchronous Keep-Alive client for Minecraft Engineering Bridge."""

    def __init__(
        self,
        base_url: str = "http://127.0.0.1:28888",
        token: str | None = None,
        timeout_seconds: float = 5.0,
    ) -> None:
        self.base_url = base_url.rstrip("/")
        if not token:
            token = self._auto_discover_token()
        self.token = token
        self.timeout = timeout_seconds
        self._client_lock = threading.Lock()
        self._http_client: httpx.Client | None = None
        self._limits = httpx.Limits(
            max_connections=20,
            max_keepalive_connections=10,
            keepalive_expiry=30.0,
        )

    def _get_http_client(self) -> httpx.Client:
        with self._client_lock:
            if self._http_client is None or self._http_client.is_closed:
                self._http_client = httpx.Client(
                    timeout=self.timeout,
                    limits=self._limits,
                )
            return self._http_client

    def close(self) -> None:
        """Close the shared Keep-Alive HTTP session."""
        with self._client_lock:
            if self._http_client is not None and not self._http_client.is_closed:
                self._http_client.close()
                self._http_client = None

    def __enter__(self) -> Self:
        self._get_http_client()
        return self

    def __exit__(
        self,
        exc_type: type[BaseException] | None,
        exc_val: BaseException | None,
        exc_tb: TracebackType | None,
    ) -> None:
        self.close()

    def __del__(self) -> None:
        if getattr(self, "_http_client", None) is not None and not self._http_client.is_closed:
            self._http_client.close()

    @staticmethod
    def _auto_discover_token() -> str | None:
        import os
        import pathlib

        env_tok = os.environ.get("BRIDGE_TOKEN")
        if env_tok:
            return env_tok.strip()

        candidate_paths = [
            pathlib.Path(
                os.environ.get(
                    "PRISMLAUNCHER_DATA_DIR",
                    pathlib.Path.home() / "AppData" / "Roaming" / "PrismLauncher",
                )
            )
            / "instances"
            / "1.21.1-engineering-test"
            / "minecraft"
            / "config"
            / ".bridge_token",
            pathlib.Path("./.bridge_token"),
        ]
        for p in candidate_paths:
            try:
                if p.is_file():
                    content = p.read_text(encoding="utf-8").strip()
                    if content:
                        logger.debug("Discovered bridge token from %s", p)
                        return content
            except Exception as e:
                logger.debug("Could not read token candidate from %s: %s", p, e)
        return None

    def _headers(self, requires_auth: bool = True) -> dict[str, str]:
        headers = {"Accept": "application/json"}
        if requires_auth and self.token:
            headers["X-Bridge-Token"] = self.token
        return headers

    def _request(
        self,
        method: str,
        path: str,
        *,
        requires_auth: bool = True,
        params: dict[str, Any] | None = None,
        json: Any = None,
        content: str | bytes | None = None,
        timeout: float | None = None,
        error_context: str = "Bridge request failed",
    ) -> httpx.Response:
        url = f"{self.base_url}{path}"
        headers = self._headers(requires_auth=requires_auth)
        if json is not None or content is not None:
            headers["Content-Type"] = "application/json"

        try:
            http_client = self._get_http_client()
            req_kwargs: dict[str, Any] = {"headers": headers}
            if params is not None:
                req_kwargs["params"] = params
            if json is not None:
                req_kwargs["json"] = json
            if content is not None:
                req_kwargs["content"] = content
            if timeout is not None:
                req_kwargs["timeout"] = timeout

            resp = http_client.request(method, url, **req_kwargs)
            if resp.status_code == 401:
                raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
            resp.raise_for_status()
            return resp
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"{error_context}: {e}") from e

    def get_health(self) -> HealthResponse:
        """Fetch bridge health status (Open endpoint)."""
        url = f"{self.base_url}/api/v1/health"
        resp = self._request(
            "GET",
            "/api/v1/health",
            requires_auth=False,
            error_context=f"Failed to connect to Bridge at {url}",
        )
        return HealthResponse.model_validate_json(resp.text)

    def get_status(self) -> StatusResponse:
        """Fetch complete verified Minecraft and Bridge state (Level 1 Read-only)."""
        resp = self._request(
            "GET",
            "/api/v1/status",
            error_context="Failed to fetch status from Bridge",
        )
        return StatusResponse.model_validate_json(resp.text)

    def get_mods(self, query: str | None = None) -> ModsResponse:
        """Fetch list of all loaded mods with metadata, optionally filtered (Level 1 Read-only)."""
        params = {"q": query} if query else None
        resp = self._request(
            "GET",
            "/api/v1/mods",
            params=params,
            error_context="Failed to fetch mods from Bridge",
        )
        return ModsResponse.model_validate_json(resp.text)

    def get_frametimes(self, limit: int = 1000) -> FrametimesResponse:
        """Fetch recent frametime telemetry (Level 1 Read-only)."""
        resp = self._request(
            "GET",
            "/api/v1/telemetry/frametimes",
            params={"limit": limit},
            error_context="Failed to fetch frametimes",
        )
        return FrametimesResponse.model_validate_json(resp.text)

    def get_benchmark_session(self) -> dict[str, Any]:
        """Query current benchmark session phase and status."""
        resp = self._request(
            "GET",
            "/api/v1/benchmark/session",
            error_context="Failed to query benchmark session",
        )
        return resp.json()

    def post_benchmark_action(
        self, action: str, test_id: str | None = None
    ) -> dict[str, Any]:
        """Signal benchmark phase transition (START_WARMUP, START_RECORDING, STOP, RESET)."""
        resp = self._request(
            "POST",
            "/api/v1/benchmark/session",
            json={"action": action, "test_id": test_id},
            error_context=f"Failed to signal benchmark action '{action}'",
        )
        return resp.json()

    def update_graphics(self, settings: GraphicsUpdateRequest) -> CommandResponse:
        """Apply approved graphics settings (Level 2 Controlled Diagnosis)."""
        resp = self._request(
            "POST",
            "/api/v1/config/graphics",
            json=settings.model_dump(exclude_none=True),
            error_context="Failed to update graphics settings",
        )
        return CommandResponse.model_validate_json(resp.text)

    def rollback_graphics(self) -> dict[str, Any]:
        """Restore graphics settings from the most recent pre-flight snapshot."""
        resp = self._request(
            "POST",
            "/api/v1/config/rollback",
            json={},
            error_context="Failed to rollback graphics",
        )
        return resp.json()

    def get_snapshots(self) -> dict[str, Any]:
        """List all available pre-flight snapshots."""
        resp = self._request(
            "GET",
            "/api/v1/config/snapshots",
            error_context="Failed to fetch snapshots",
        )
        return resp.json()

    def start_jfr(
        self, name: str | None = None, preset: str = "profile"
    ) -> dict[str, Any]:
        """Start a Java Flight Recorder (JFR) profiling recording."""
        resp = self._request(
            "POST",
            "/api/v1/profiler/jfr",
            json={"action": "START", "name": name, "preset": preset},
            error_context="Failed to start JFR recording",
        )
        return resp.json()

    def stop_jfr(self) -> dict[str, Any]:
        """Stop active JFR recording and dump .jfr file."""
        resp = self._request(
            "POST",
            "/api/v1/profiler/jfr",
            json={"action": "STOP"},
            error_context="Failed to stop JFR recording",
        )
        return resp.json()

    def get_jfr_status(self) -> dict[str, Any]:
        """Query status of JFR profiler."""
        resp = self._request(
            "GET",
            "/api/v1/profiler/jfr",
            error_context="Failed to query JFR status",
        )
        return resp.json()

    def get_threads_diagnostics(self) -> dict[str, Any]:
        """Capture complete thread dump and deadlock analysis."""
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/threads",
            error_context="Failed to capture thread dump",
        )
        return resp.json()

    def get_gc_diagnostics(self) -> dict[str, Any]:
        """Capture GC metrics and memory pool status."""
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/gc",
            error_context="Failed to capture GC diagnostics",
        )
        return resp.json()

    def get_spark_diagnostics(self) -> dict[str, Any]:
        """Query spark profiler live statistics if installed."""
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/spark",
            error_context="Failed to query spark diagnostics",
        )
        return resp.json()

    def get_worlds(self) -> WorldsResponse:
        """Enumerate local worlds and query active world status (Level 1 Read-only)."""
        resp = self._request(
            "GET",
            "/api/v1/worlds",
            error_context="Failed to fetch worlds",
        )
        return WorldsResponse.model_validate_json(resp.text)

    def join_world(
        self,
        world_name: str | None = None,
        server_address: str | None = None,
        wait_for_ready: bool = True,
        timeout_seconds: float = 30.0,
    ) -> WorldActionResponse:
        """Trigger automated world join (singleplayer or multiplayer) with optional readiness polling."""
        payload = WorldJoinRequest(
            world_name=world_name, server_address=server_address
        ).model_dump(exclude_none=True)
        resp = self._request(
            "POST",
            "/api/v1/world/join",
            json=payload,
            error_context="Failed to initiate world join",
        )
        action_resp = WorldActionResponse.model_validate_json(resp.text)

        if wait_for_ready and not action_resp.is_ready:
            start_t = time.time()
            while time.time() - start_t < timeout_seconds:
                time.sleep(0.5)
                try:
                    w = self.get_worlds()
                    if w.is_ready and w.in_world:
                        action_resp.is_ready = True
                        action_resp.in_world = True
                        action_resp.status = "READY"
                        break
                except (BridgeClientError, httpx.HTTPError) as e:
                    logger.debug("Waiting for world readiness: %s", e)

        return action_resp

    def leave_world(self) -> WorldActionResponse:
        """Safely disconnect from active world and return to TitleScreen."""
        resp = self._request(
            "POST",
            "/api/v1/world/leave",
            json={},
            error_context="Failed to disconnect from world",
        )
        return WorldActionResponse.model_validate_json(resp.text)

    # --- Autonomous Gameplay & Player Control Methods ---

    def get_player_state(
        self,
        non_empty: bool = False,
        compact: bool = False,
        fields: list[str] | None = None,
        since_rev: int | None = None,
    ) -> PlayerStateResponse:
        """Fetch real-time autonomous player state, inventory, and environment."""
        params: dict[str, Any] = {}
        if non_empty:
            params["non_empty"] = "true"
        if compact:
            params["compact"] = "true"
        if fields:
            params["fields"] = ",".join(fields)
        if since_rev is not None:
            params["since_rev"] = since_rev
        resp = self._request(
            "GET",
            "/api/v1/gameplay/state",
            params=params or None,
            error_context="Failed to fetch player state",
        )
        return PlayerStateResponse.model_validate_json(resp.text)

    def get_player_inventory(
        self,
        non_empty: bool = False,
        compact: bool = False,
        since_rev: int | None = None,
    ) -> Inventory:
        """Fetch detailed inventory and equipment slots."""
        params: dict[str, Any] = {}
        if non_empty:
            params["non_empty"] = "true"
        if compact:
            params["compact"] = "true"
        if since_rev is not None:
            params["since_rev"] = since_rev
        resp = self._request(
            "GET",
            "/api/v1/gameplay/inventory",
            params=params or None,
            error_context="Failed to fetch inventory",
        )
        return Inventory.model_validate_json(resp.text)

    get_inventory = get_player_inventory

    def set_player_look(
        self, yaw: float, pitch: float, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Update player rotation / gaze angles."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/look",
            json={"yaw": yaw, "pitch": pitch, "allow_mutations": allow_mutations},
            error_context="Failed to set player look",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def apply_player_input(
        self,
        forward: float = 0.0,
        sideways: float = 0.0,
        jump: bool = False,
        sneak: bool = False,
        sprint: bool = False,
        duration_ms: int = 100,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Simulate keyboard movement inputs."""
        payload = {
            "forward": forward,
            "sideways": sideways,
            "jump": jump,
            "sneak": sneak,
            "sprint": sprint,
            "duration_ms": duration_ms,
            "allow_mutations": allow_mutations,
        }
        resp = self._request(
            "POST",
            "/api/v1/gameplay/input",
            json=payload,
            error_context="Failed to apply player input",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def perform_player_action(
        self,
        action: str,
        hand: str = "MAIN_HAND",
        duration_ms: int = 100,
        sneak: bool = False,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Execute action: USE (with crosshair block/entity/item & sneak), ATTACK, EAT, DROP, SWAP_HANDS, DOUBLE_JUMP."""
        payload = {
            "action": action,
            "hand": hand,
            "duration_ms": duration_ms,
            "sneak": sneak,
            "allow_mutations": allow_mutations,
        }
        resp = self._request(
            "POST",
            "/api/v1/gameplay/action",
            json=payload,
            error_context=f"Failed to perform action '{action}'",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def equip_item(
        self,
        source_slot: int,
        destination: str = "MAIN_HAND",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Equip an item from a source slot to a destination (e.g. MAIN_HAND, OFF_HAND, HEAD)."""
        payload = {
            "source_slot": source_slot,
            "destination": destination,
            "allow_mutations": allow_mutations,
        }
        resp = self._request(
            "POST",
            "/api/v1/gameplay/inventory/equip",
            json=payload,
            error_context="Failed to equip item",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def give_item(
        self,
        item_id: str,
        count: int = 1,
        custom_name: str | None = None,
        lore: list[str] | None = None,
        custom_data: dict[str, str] | None = None,
        components_snbt: str | None = None,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Grant an item for isolated testing with optional 1.21.1 components_snbt."""
        payload: dict[str, Any] = {
            "item_id": item_id,
            "count": count,
            "custom_name": custom_name,
            "lore": lore or [],
            "custom_data": custom_data or {},
            "allow_mutations": allow_mutations,
        }
        if components_snbt is not None:
            payload["components_snbt"] = components_snbt
        resp = self._request(
            "POST",
            "/api/v1/gameplay/inventory/give",
            json=payload,
            error_context=f"Failed to give item '{item_id}'",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def damage_player(
        self,
        amount: float,
        damage_type: str = "generic",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Inflict authoritative damage to test combat, armor, or emergency rescue mechanics."""
        payload = {
            "amount": amount,
            "damage_type": damage_type,
            "allow_mutations": allow_mutations,
        }
        resp = self._request(
            "POST",
            "/api/v1/gameplay/damage",
            json=payload,
            error_context="Failed to damage player",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def set_player_health(
        self,
        health: float,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Set player health directly under IntegratedServer authority."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/health",
            json={"health": health, "allow_mutations": allow_mutations},
            error_context="Failed to set player health",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def select_hotbar_slot(
        self, slot_index: int, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Select active player hotbar slot (0..8)."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/inventory/hotbar",
            json={"slot_index": slot_index, "allow_mutations": allow_mutations},
            error_context=f"Failed to select hotbar slot {slot_index}",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def execute_command(
        self, command: str, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Execute a safe Minecraft gameplay test command with direct server feedback."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/command",
            json={"command": command, "allow_mutations": allow_mutations},
            error_context=f"Failed to execute command '{command}'",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def execute_commands_batch(
        self,
        commands: list[str],
        stop_on_error: bool = False,
        include_feedback: bool = True,
        allow_mutations: bool = True,
        chunk_size: int = 500,
        timeout_seconds: float = 30.0,
    ) -> CommandBatchResponse:
        """Execute a batch of commands synchronously on IntegratedServer with auto-chunking."""
        if not commands:
            raise BridgeClientError("commands list must not be empty")
        effective_chunk = chunk_size if chunk_size > 0 else 500

        if len(commands) <= effective_chunk:
            resp = self._request(
                "POST",
                "/api/v1/gameplay/commands/batch",
                json={
                    "commands": commands,
                    "stop_on_error": stop_on_error,
                    "include_feedback": include_feedback,
                    "allow_mutations": allow_mutations,
                },
                timeout=timeout_seconds,
                error_context="Failed to execute command batch",
            )
            return CommandBatchResponse.model_validate_json(resp.text)

        merged_results: list[CommandExecutionResult] = []
        succeeded = 0
        failed = 0
        stopped_early = False
        total_duration_ms = 0
        adapter_type = "UNKNOWN"
        is_live = False

        for offset in range(0, len(commands), effective_chunk):
            chunk = commands[offset : offset + effective_chunk]
            resp = self._request(
                "POST",
                "/api/v1/gameplay/commands/batch",
                json={
                    "commands": chunk,
                    "stop_on_error": stop_on_error,
                    "include_feedback": include_feedback,
                    "allow_mutations": allow_mutations,
                },
                timeout=timeout_seconds,
                error_context=f"Failed to execute command batch chunk at offset {offset}",
            )
            batch_resp = CommandBatchResponse.model_validate_json(resp.text)
            adapter_type = batch_resp.adapter_type
            is_live = batch_resp.is_live
            succeeded += batch_resp.succeeded
            failed += batch_resp.failed
            total_duration_ms += batch_resp.duration_ms
            for r in batch_resp.results:
                merged_results.append(
                    CommandExecutionResult(
                        index=offset + r.index,
                        command=r.command,
                        success=r.success,
                        result_value=r.result_value,
                        feedback=r.feedback,
                    )
                )
            if stop_on_error and (batch_resp.stopped_early or batch_resp.failed > 0):
                stopped_early = True
                break

        return CommandBatchResponse(
            status="OK",
            success=(failed == 0),
            adapter_type=adapter_type,
            is_live=is_live,
            total=len(commands),
            succeeded=succeeded,
            failed=failed,
            stopped_early=stopped_early,
            duration_ms=total_duration_ms,
            error=None,
            results=merged_results,
        )

    def capture_screenshot(
        self,
        filename_prefix: str = "bridge_capture",
        crop: str = "full",
        crop_margin: int = 24,
        annotate: bool = False,
        annotate_empty_slots: bool = False,
        grid: bool = False,
    ) -> ScreenshotResponse:
        """Capture visual frame (full or GUI-cropped Set-of-Mark annotated) directly from Minecraft framebuffer."""
        payload: dict[str, Any] = {
            "filename_prefix": filename_prefix,
            "crop": crop,
            "crop_margin": crop_margin,
            "annotate": annotate,
            "annotate_empty_slots": annotate_empty_slots,
            "grid": grid,
        }
        resp = self._request(
            "POST",
            "/api/v1/gameplay/screenshot",
            json=payload,
            error_context="Failed to capture screenshot",
        )
        return ScreenshotResponse.model_validate_json(resp.text)

    def emergency_stop(self) -> EmergencyStopResponse:
        """Emergency stop: immediately halts and releases all keys and actions."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/stop",
            json={},
            error_context="Failed to execute emergency stop",
        )
        return EmergencyStopResponse.model_validate_json(resp.text)

    def get_capabilities(self) -> CapabilitiesResponse:
        """Query the dynamic agent capability registry."""
        resp = self._request(
            "GET",
            "/api/v1/capabilities",
            error_context="Failed to query capabilities",
        )
        return CapabilitiesResponse.model_validate_json(resp.text)

    def get_gui_state(
        self,
        non_empty: bool = False,
        compact: bool = False,
        fields: list[str] | None = None,
        since_rev: int | None = None,
    ) -> GuiState:
        """Query active screen, dimensions, GUI coordinates, recursive widgets/tooltips, and slots."""
        params: dict[str, Any] = {}
        if non_empty:
            params["non_empty"] = "true"
        if compact:
            params["compact"] = "true"
        if fields:
            params["fields"] = ",".join(fields)
        if since_rev is not None:
            params["since_rev"] = since_rev
        resp = self._request(
            "GET",
            "/api/v1/gameplay/gui",
            params=params or None,
            error_context="Failed to query GUI state",
        )
        return GuiState.model_validate_json(resp.text)

    def open_gui(self, allow_mutations: bool = True) -> GameplayActionResponse:
        """Open player inventory screen."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/gui/open",
            json={"allow_mutations": allow_mutations},
            error_context="Failed to open GUI",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def close_gui(self, allow_mutations: bool = True) -> GameplayActionResponse:
        """Close active GUI screen."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/gui/close",
            json={"allow_mutations": allow_mutations},
            error_context="Failed to close GUI",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def click_gui_slot(
        self,
        slot_id: int,
        button: int = 0,
        action_type: str = "PICKUP",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Interact with a specific slot in the active ScreenHandler."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/gui/slot",
            json={
                "slot_id": slot_id,
                "button": button,
                "action_type": action_type,
                "allow_mutations": allow_mutations,
            },
            error_context=f"Failed to click GUI slot {slot_id}",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def click_gui_button(
        self,
        widget_index: int = -1,
        widget_label: str | None = None,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Click an interactive widget/button on the active screen."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/gui/button",
            json={
                "widget_index": widget_index,
                "widget_label": widget_label,
                "allow_mutations": allow_mutations,
            },
            error_context="Failed to click GUI button",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def write_gui_text(
        self, text: str, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Type text into focused edit box or text field."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/gui/text",
            json={"text": text, "allow_mutations": allow_mutations},
            error_context="Failed to write GUI text",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def gui_mouse(
        self,
        x: float,
        y: float,
        button: int = 0,
        action: str = "CLICK",
        scroll_delta: float = 0.0,
        horizontal_delta: float = 0.0,
        shift: bool = False,
        ctrl: bool = False,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Execute coordinate-based mouse interaction (CLICK, PRESS, RELEASE, SCROLL, MOVE) on active GUI."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/gui/mouse",
            json={
                "x": x,
                "y": y,
                "button": button,
                "action": action,
                "scroll_delta": scroll_delta,
                "horizontal_delta": horizontal_delta,
                "shift": shift,
                "ctrl": ctrl,
                "allow_mutations": allow_mutations,
            },
            error_context="Failed to perform GUI mouse interaction",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def gui_act(
        self,
        selector: str,
        button: int = 0,
        action: str = "CLICK",
        scroll_delta: float = 0.0,
        horizontal_delta: float = 0.0,
        shift: bool = False,
        ctrl: bool = False,
        wait_ticks: int = 2,
        allow_mutations: bool = True,
    ) -> GuiActResponse:
        """Resolve semantic widget/slot selector (tooltip~=, text~=, widget:index=, slot:item=, slot:, xy:), interact, and return deltas."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/gui/act",
            json={
                "selector": selector,
                "button": button,
                "action": action,
                "scroll_delta": scroll_delta,
                "horizontal_delta": horizontal_delta,
                "shift": shift,
                "ctrl": ctrl,
                "wait_ticks": wait_ticks,
                "allow_mutations": allow_mutations,
            },
            error_context=f"Failed semantic GUI action '{selector}'",
        )
        return GuiActResponse.model_validate_json(resp.text)

    def get_target(self) -> TargetInfo:
        """Query current targeted block or entity crosshair raycast."""
        resp = self._request(
            "GET",
            "/api/v1/gameplay/target",
            error_context="Failed to query target",
        )
        return TargetInfo.model_validate_json(resp.text)

    def look_at(
        self, x: float, y: float, z: float, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Direct camera pitch and yaw towards absolute 3D world coordinates."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/look-at",
            json={"x": x, "y": y, "z": z, "allow_mutations": allow_mutations},
            error_context="Failed to look at coordinates",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def mine_block(
        self,
        x: int,
        y: int,
        z: int,
        duration_ms: int = 500,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Mine block at coordinates via standard client interaction."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/block/mine",
            json={
                "x": x,
                "y": y,
                "z": z,
                "duration_ms": duration_ms,
                "allow_mutations": allow_mutations,
            },
            error_context="Failed to mine block",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def place_block(
        self,
        x: int,
        y: int,
        z: int,
        face: str = "up",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Place held block against target block face."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/block/place",
            json={
                "x": x,
                "y": y,
                "z": z,
                "face": face,
                "allow_mutations": allow_mutations,
            },
            error_context="Failed to place block",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def interact_block(
        self,
        x: int,
        y: int,
        z: int,
        face: str = "up",
        hand: str = "MAIN_HAND",
        sneak: bool = False,
        inside_block: bool = False,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Perform right-click interaction against block coordinates with optional sneak."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/block/interact",
            json={
                "x": x,
                "y": y,
                "z": z,
                "face": face,
                "hand": hand,
                "sneak": sneak,
                "inside_block": inside_block,
                "allow_mutations": allow_mutations,
            },
            error_context=f"Failed to interact with block at ({x},{y},{z})",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def equip_accessory(
        self,
        source_slot: int,
        accessory_slot: str,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Equip item from inventory into Accessories or Trinkets slot."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/accessory/equip",
            json={
                "source_slot": source_slot,
                "accessory_slot": accessory_slot,
                "allow_mutations": allow_mutations,
            },
            error_context="Failed to equip accessory",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    def get_chat(
        self,
        limit: int = 50,
        query: str | None = None,
    ) -> ChatResponse:
        """Retrieve recent in-game chat and HUD system messages."""
        params: dict[str, Any] = {"limit": limit}
        if query:
            params["query"] = query
        resp = self._request(
            "GET",
            "/api/v1/gameplay/chat",
            params=params,
            error_context="Failed to retrieve chat messages",
        )
        return ChatResponse.model_validate_json(resp.text)

    def press_key(
        self,
        key_code: int = 0,
        key_name: str | None = None,
        duration_ms: int = 100,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Inject direct key press into client (e.g. GLFW_KEY_K or key_name='K')."""
        resp = self._request(
            "POST",
            "/api/v1/gameplay/key",
            json={
                "key_code": key_code,
                "key_name": key_name,
                "duration_ms": duration_ms,
                "allow_mutations": allow_mutations,
            },
            error_context="Failed to press key",
        )
        return GameplayActionResponse.model_validate_json(resp.text)

    # ==============================================================
    # Autonomous World Perception & Spatial Intelligence API 3.0
    # ==============================================================

    def inspect_block(self, x: int, y: int, z: int) -> BlockInspection:
        """Inspect a single block and all its canonical BlockState properties."""
        resp = self._request(
            "GET",
            "/api/v1/world/block/inspect",
            params={"x": x, "y": y, "z": z},
            error_context=f"Failed to inspect block at ({x},{y},{z})",
        )
        return BlockInspection.model_validate_json(resp.text)

    def scan_region(
        self,
        min_x: int,
        min_y: int,
        min_z: int,
        max_x: int,
        max_y: int,
        max_z: int,
        include_air: bool = False,
        offset: int = 0,
        limit: int = 1024,
    ) -> RegionScanResponse:
        """Scan a 3D bounding box with pagination and filtering."""
        resp = self._request(
            "POST",
            "/api/v1/world/region/scan",
            json={
                "min_x": min_x,
                "min_y": min_y,
                "min_z": min_z,
                "max_x": max_x,
                "max_y": max_y,
                "max_z": max_z,
                "include_air": include_air,
                "offset": offset,
                "limit": limit,
            },
            error_context="Failed to scan region",
        )
        return RegionScanResponse.model_validate_json(resp.text)

    def search_blocks(
        self,
        origin_x: int,
        origin_y: int,
        origin_z: int,
        radius: int = 16,
        block_id: str | None = None,
        limit: int = 64,
    ) -> BlockSearchResponse:
        """Search for blocks matching criteria within radius."""
        resp = self._request(
            "POST",
            "/api/v1/world/block/search",
            json={
                "origin_x": origin_x,
                "origin_y": origin_y,
                "origin_z": origin_z,
                "radius": radius,
                "block_id": block_id,
                "limit": limit,
            },
            error_context="Failed to search blocks",
        )
        return BlockSearchResponse.model_validate_json(resp.text)

    def watch_block(self, x: int, y: int, z: int, action: str = "CHECK") -> BlockWatchResponse:
        """Watch a coordinate for block change detection."""
        resp = self._request(
            "POST",
            "/api/v1/world/block/watch",
            json={"x": x, "y": y, "z": z, "action": action},
            error_context=f"Failed to watch block at ({x},{y},{z})",
        )
        return BlockWatchResponse.model_validate_json(resp.text)

    def inspect_container(
        self,
        x: int,
        y: int,
        z: int,
        side: str | None = None,
        include_nbt: bool = False,
        non_empty: bool = False,
        compact: bool = False,
    ) -> ContainerInspection:
        """Inspect container (Vanilla Inventory or Fabric ItemStorage.SIDED) contents and optional NBT."""
        params: dict[str, Any] = {"x": x, "y": y, "z": z}
        if side is not None:
            params["side"] = side
        if include_nbt:
            params["include_nbt"] = "true"
        if non_empty:
            params["non_empty"] = "true"
        if compact:
            params["compact"] = "true"
        resp = self._request(
            "GET",
            "/api/v1/world/container/inspect",
            params=params,
            error_context=f"Failed to inspect container at ({x},{y},{z})",
        )
        return ContainerInspection.model_validate_json(resp.text)

    def inspect_block_entity(
        self,
        x: int,
        y: int,
        z: int,
        side: str | None = None,
    ) -> ContainerInspection:
        """Inspect block entity details including server NBT (SNBT & JSON) and Fabric Transfer storage."""
        params: dict[str, Any] = {"x": x, "y": y, "z": z}
        if side is not None:
            params["side"] = side
        resp = self._request(
            "GET",
            "/api/v1/world/block-entity/inspect",
            params=params,
            error_context=f"Failed to inspect block entity at ({x},{y},{z})",
        )
        return ContainerInspection.model_validate_json(resp.text)

    def scan_entities(
        self,
        origin_x: float | None = None,
        origin_y: float | None = None,
        origin_z: float | None = None,
        radius: float = 32.0,
        category: str | None = None,
        entity_type: str | None = None,
        limit: int = 64,
    ) -> EntityScanResponse:
        """Scan for entities around coordinates or player."""
        payload: dict[str, Any] = {"radius": radius, "limit": limit}
        if origin_x is not None:
            payload["origin_x"] = origin_x
        if origin_y is not None:
            payload["origin_y"] = origin_y
        if origin_z is not None:
            payload["origin_z"] = origin_z
        if category:
            payload["category"] = category
        if entity_type:
            payload["entity_type"] = entity_type

        resp = self._request(
            "POST",
            "/api/v1/world/entity/scan",
            json=payload,
            error_context="Failed to scan entities",
        )
        return EntityScanResponse.model_validate_json(resp.text)

    def inspect_entity(self, uuid: str) -> EntityInspection:
        """Inspect detailed attributes of a specific entity by UUID."""
        resp = self._request(
            "GET",
            "/api/v1/world/entity/inspect",
            params={"uuid": uuid},
            error_context=f"Failed to inspect entity {uuid}",
        )
        return EntityInspection.model_validate_json(resp.text)

    def track_entity(self, uuid: str) -> EntityTrackResponse:
        """Track entity position, motion, and status changes."""
        resp = self._request(
            "POST",
            "/api/v1/world/entity/track",
            json={"uuid": uuid},
            error_context=f"Failed to track entity {uuid}",
        )
        return EntityTrackResponse.model_validate_json(resp.text)

    def query_spatial(
        self,
        origin_x: int,
        origin_y: int,
        origin_z: int,
        radius: int = 8,
        check_walkable: bool = True,
    ) -> SpatialQueryResponse:
        """Query spatial voxels, solid/air counts, hazards, and walkable clearance."""
        resp = self._request(
            "POST",
            "/api/v1/world/spatial/query",
            json={
                "origin_x": origin_x,
                "origin_y": origin_y,
                "origin_z": origin_z,
                "radius": radius,
                "check_walkable": check_walkable,
            },
            error_context="Failed to query spatial",
        )
        return SpatialQueryResponse.model_validate_json(resp.text)

    def query_raycast(
        self,
        origin_x: float | None = None,
        origin_y: float | None = None,
        origin_z: float | None = None,
        dir_x: float | None = None,
        dir_y: float | None = None,
        dir_z: float | None = None,
        max_distance: float = 20.0,
        include_fluids: bool = False,
        include_entities: bool = True,
    ) -> RaycastInspection:
        """Perform 3D raycast from custom ray or player crosshair."""
        payload: dict[str, Any] = {
            "max_distance": max_distance,
            "include_fluids": include_fluids,
            "include_entities": include_entities,
        }
        if origin_x is not None and origin_y is not None and origin_z is not None:
            payload["origin_x"] = origin_x
            payload["origin_y"] = origin_y
            payload["origin_z"] = origin_z
        if dir_x is not None and dir_y is not None and dir_z is not None:
            payload["dir_x"] = dir_x
            payload["dir_y"] = dir_y
            payload["dir_z"] = dir_z

        resp = self._request(
            "POST",
            "/api/v1/world/raycast/query",
            json=payload,
            error_context="Failed to query raycast",
        )
        return RaycastInspection.model_validate_json(resp.text)

    def get_player_perception(self) -> PlayerPerception:
        """Read full player perception, gaze vector, crosshair target, and reachability."""
        resp = self._request(
            "GET",
            "/api/v1/player/perception",
            error_context="Failed to get player perception",
        )
        return PlayerPerception.model_validate_json(resp.text)

    def inspect_navigation(
        self,
        dest_x: float,
        dest_y: float,
        dest_z: float,
        start_x: float | None = None,
        start_y: float | None = None,
        start_z: float | None = None,
    ) -> NavigationPath:
        """Evaluate path walkability, stairs, and drop hazards to destination."""
        payload: dict[str, Any] = {
            "dest_x": dest_x,
            "dest_y": dest_y,
            "dest_z": dest_z,
        }
        if start_x is not None and start_y is not None and start_z is not None:
            payload["start_x"] = start_x
            payload["start_y"] = start_y
            payload["start_z"] = start_z

        resp = self._request(
            "POST",
            "/api/v1/world/navigation/inspect",
            json=payload,
            error_context="Failed to inspect navigation",
        )
        return NavigationPath.model_validate_json(resp.text)

    def create_observation_snapshot(
        self,
        min_x: int,
        min_y: int,
        min_z: int,
        max_x: int,
        max_y: int,
        max_z: int,
        custom_id: str | None = None,
    ) -> ObservationSnapshot:
        """Create a bounded world snapshot of blocks and entities."""
        payload: dict[str, Any] = {
            "min_x": min_x,
            "min_y": min_y,
            "min_z": min_z,
            "max_x": max_x,
            "max_y": max_y,
            "max_z": max_z,
        }
        if custom_id:
            payload["custom_id"] = custom_id

        resp = self._request(
            "POST",
            "/api/v1/world/observation/snapshot",
            json=payload,
            error_context="Failed to create observation snapshot",
        )
        return ObservationSnapshot.model_validate_json(resp.text)

    def diff_observation_snapshots(
        self,
        base_snapshot_id: str,
        target_snapshot_id: str | None = None,
    ) -> ObservationDiff:
        """Compute delta between base snapshot and target snapshot or current world."""
        payload: dict[str, Any] = {"base_snapshot_id": base_snapshot_id}
        if target_snapshot_id:
            payload["target_snapshot_id"] = target_snapshot_id

        resp = self._request(
            "POST",
            "/api/v1/world/observation/diff",
            json=payload,
            error_context="Failed to diff observation snapshots",
        )
        return ObservationDiff.model_validate_json(resp.text)

    # --- Bridge 4.0 Diagnostics & Tracing Endpoints ---

    def query_events(
        self,
        event_type: str | None = None,
        correlation_id: str | None = None,
        since_tick: int | None = None,
        limit: int = 100,
    ) -> EventQueryResponse:
        """Query diagnostic event ring buffer with filters."""
        params: dict[str, Any] = {"limit": limit}
        if event_type:
            params["type"] = event_type
        if correlation_id:
            params["correlationId"] = correlation_id
        if since_tick is not None:
            params["sinceTick"] = since_tick
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/events",
            params=params,
            error_context="Failed to query events",
        )
        return EventQueryResponse.model_validate_json(resp.text)

    def query_packets(
        self,
        direction: str | None = None,
        packet_type: str | None = None,
        limit: int = 100,
    ) -> PacketQueryResponse:
        """Query packet trace ring buffer."""
        params: dict[str, Any] = {"limit": limit}
        if direction:
            params["direction"] = direction
        if packet_type:
            params["type"] = packet_type
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/packets",
            params=params,
            error_context="Failed to query packets",
        )
        return PacketQueryResponse.model_validate_json(resp.text)

    def set_packet_tracing(self, enabled: bool) -> PacketConfigResponse:
        """Configure packet tracing on or off."""
        resp = self._request(
            "POST",
            "/api/v1/diagnostics/packets/config",
            json={"enabled": enabled},
            error_context="Failed to configure packet tracing",
        )
        return PacketConfigResponse.model_validate_json(resp.text)

    def get_tick_diagnostics(self, samples: int = 60) -> TickDiagnosticsResponse:
        """Query tick diagnostics including MSPT, TPS, and scheduler counts."""
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/ticks",
            params={"samples": samples},
            error_context="Failed to get tick diagnostics",
        )
        return TickDiagnosticsResponse.model_validate_json(resp.text)

    def begin_mod_trace(
        self,
        trace_id: str,
        action_name: str,
        held_item: str | None = None,
        target_block: str | None = None,
    ) -> ModInteractionReport:
        """Initiate mod interaction trace session."""
        payload: dict[str, Any] = {"traceId": trace_id, "actionName": action_name}
        if held_item:
            payload["heldItem"] = held_item
        if target_block:
            payload["targetBlock"] = target_block
        resp = self._request(
            "POST",
            "/api/v1/diagnostics/tracer/begin",
            json=payload,
            error_context="Failed to begin mod trace",
        )
        return ModInteractionReport.model_validate_json(resp.text)

    def end_mod_trace(self, trace_id: str) -> ModInteractionReport:
        """End mod interaction trace and return verified interaction report."""
        resp = self._request(
            "POST",
            "/api/v1/diagnostics/tracer/end",
            json={"traceId": trace_id},
            error_context="Failed to end mod trace",
        )
        return ModInteractionReport.model_validate_json(resp.text)

    # --- Bridge 4.0 Data Component & Registry Inspection ---

    def inspect_item(
        self,
        target_slot: str = "MAIN_HAND",
        container_slot: int | None = None,
        container_x: int | None = None,
        container_y: int | None = None,
        container_z: int | None = None,
    ) -> ItemStackInspectionSummary:
        """Inspect 1.21.1 Data Components, enchantments, and lore of an item stack."""
        params: dict[str, Any] = {"targetSlot": target_slot}
        if container_slot is not None:
            params["containerSlot"] = container_slot
        if container_x is not None:
            params["containerX"] = container_x
        if container_y is not None:
            params["containerY"] = container_y
        if container_z is not None:
            params["containerZ"] = container_z
        resp = self._request(
            "GET",
            "/api/v1/inspect/item",
            params=params,
            error_context="Failed to inspect item",
        )
        return ItemStackInspectionSummary.model_validate_json(resp.text)

    def diff_item_stacks(
        self,
        base_slot: str = "MAIN_HAND",
        target_slot: str = "OFF_HAND",
    ) -> ItemStackDiffSummary:
        """Diff two item stacks by data components and properties."""
        resp = self._request(
            "POST",
            "/api/v1/inspect/item/diff",
            json={"baseSlot": base_slot, "targetSlot": target_slot},
            error_context="Failed to diff item stacks",
        )
        return ItemStackDiffSummary.model_validate_json(resp.text)

    def query_registry(
        self,
        registry_id: str = "minecraft:item",
        namespace_filter: str | None = None,
        search_filter: str | None = None,
        offset: int = 0,
        limit: int = 50,
    ) -> RegistryInspectionResponse:
        """Query entries in a dynamic Minecraft registry."""
        params: dict[str, Any] = {"registryId": registry_id, "offset": offset, "limit": limit}
        if namespace_filter:
            params["namespaceFilter"] = namespace_filter
        if search_filter:
            params["searchFilter"] = search_filter
        resp = self._request(
            "GET",
            "/api/v1/inspect/registry",
            params=params,
            error_context="Failed to query registry",
        )
        return RegistryInspectionResponse.model_validate_json(resp.text)

    def query_tag(
        self,
        registry_id: str = "minecraft:item",
        tag_id: str = "minecraft:axes",
    ) -> TagInspectionResponse:
        """Query entries in a registry tag."""
        resp = self._request(
            "GET",
            "/api/v1/inspect/tag",
            params={"registryId": registry_id, "tagId": tag_id},
            error_context="Failed to query tag",
        )
        return TagInspectionResponse.model_validate_json(resp.text)

    # --- Bridge 4.0 Deterministic Testing & Snapshots ---

    def setup_test_fixture(self, request: TestFixtureSetupRequest) -> TestFixtureResult:
        """Set up test fixtures in the game environment."""
        resp = self._request(
            "POST",
            "/api/v1/testing/fixture/setup",
            content=request.model_dump_json(by_alias=True),
            error_context="Failed to setup test fixture",
        )
        return TestFixtureResult.model_validate_json(resp.text)

    def cleanup_test_fixture(self, request: TestFixtureCleanupRequest) -> TestFixtureResult:
        """Clean up test fixtures from the game environment."""
        resp = self._request(
            "POST",
            "/api/v1/testing/fixture/cleanup",
            content=request.model_dump_json(by_alias=True),
            error_context="Failed to cleanup test fixture",
        )
        return TestFixtureResult.model_validate_json(resp.text)

    def evaluate_assertion(self, request: AssertionRequest) -> AssertionResult:
        """Evaluate a deterministic assertion against game state or deltas."""
        resp = self._request(
            "POST",
            "/api/v1/testing/assert",
            content=request.model_dump_json(by_alias=True),
            error_context="Failed to evaluate assertion",
        )
        return AssertionResult.model_validate_json(resp.text)

    def capture_temporal_snapshot(self, snapshot_id: str | None = None) -> TemporalStateSnapshot:
        """Capture deep multi-subsystem temporal snapshot."""
        payload: dict[str, Any] = {}
        if snapshot_id:
            payload["snapshotId"] = snapshot_id
        resp = self._request(
            "POST",
            "/api/v1/testing/snapshot",
            json=payload,
            error_context="Failed to capture temporal snapshot",
        )
        return TemporalStateSnapshot.model_validate_json(resp.text)

    def get_temporal_history(
        self,
        since_tick: int | None = None,
        limit: int = 50,
    ) -> TemporalHistoryResponse:
        """Retrieve temporal snapshot timeline and deltas."""
        params: dict[str, Any] = {"limit": limit}
        if since_tick is not None:
            params["sinceTick"] = since_tick
        resp = self._request(
            "GET",
            "/api/v1/testing/history",
            params=params,
            error_context="Failed to get temporal history",
        )
        return TemporalHistoryResponse.model_validate_json(resp.text)

    # ==================== Bridge 5.0 High-Efficiency APIs ====================

    def run_pipeline(
        self,
        steps: list[dict[str, Any]],
        stop_on_error: bool = True,
        checkpoint_box: dict[str, Any] | None = None,
        auto_rollback: bool = False,
        compact: bool = True,
        allow_mutations: bool = True,
        timeout_seconds: float = 30.0,
    ) -> PipelineResponse:
        """Execute multi-step atomic pipeline (commands, interact, wait_for, gui_act, assert, auto-rollback)."""
        payload: dict[str, Any] = {
            "steps": steps,
            "stop_on_error": stop_on_error,
            "auto_rollback": auto_rollback,
            "compact": compact,
            "allow_mutations": allow_mutations,
        }
        if checkpoint_box:
            payload["checkpoint_box"] = checkpoint_box
        resp = self._request(
            "POST",
            "/api/v1/pipeline/run",
            json=payload,
            timeout=timeout_seconds,
            error_context="Failed to run atomic pipeline",
        )
        return PipelineResponse.model_validate_json(resp.text)

    def create_checkpoint(
        self,
        x1: int,
        y1: int,
        z1: int,
        x2: int,
        y2: int,
        z2: int,
        checkpoint_id: str | None = None,
        include_player: bool = True,
        allow_mutations: bool = True,
    ) -> WorldCheckpointSummary:
        """Capture an in-memory region BlockState, BlockEntity NBT, and player state checkpoint."""
        payload: dict[str, Any] = {
            "min_x": min(x1, x2),
            "min_y": min(y1, y2),
            "min_z": min(z1, z2),
            "max_x": max(x1, x2),
            "max_y": max(y1, y2),
            "max_z": max(z1, z2),
            "include_player": include_player,
            "allow_mutations": allow_mutations,
        }
        if checkpoint_id:
            payload["checkpoint_id"] = checkpoint_id
        resp = self._request(
            "POST",
            "/api/v1/world/checkpoint",
            json=payload,
            error_context="Failed to create world checkpoint",
        )
        return WorldCheckpointSummary.model_validate_json(resp.text)

    def rollback_checkpoint(
        self,
        checkpoint_id: str,
        allow_mutations: bool = True,
    ) -> WorldRollbackResponse:
        """Restore a captured region & player checkpoint immediately."""
        resp = self._request(
            "POST",
            "/api/v1/world/rollback",
            json={"checkpoint_id": checkpoint_id, "allow_mutations": allow_mutations},
            error_context=f"Failed to rollback checkpoint '{checkpoint_id}'",
        )
        return WorldRollbackResponse.model_validate_json(resp.text)

    def list_checkpoints(self) -> list[WorldCheckpointSummary]:
        """List stored world region checkpoints."""
        resp = self._request(
            "GET",
            "/api/v1/world/checkpoints",
            error_context="Failed to list world checkpoints",
        )
        data = resp.json()
        return [WorldCheckpointSummary.model_validate(item) for item in data.get("checkpoints", [])]

    def control_ticks(
        self,
        action: str = "STATUS",
        ticks: int = 1,
        rate: float = 20.0,
        wait: bool = True,
        allow_mutations: bool = True,
    ) -> TickControlResponse:
        """Control ServerTickManager (STATUS, FREEZE, UNFREEZE, STEP, SPRINT, RATE)."""
        resp = self._request(
            "POST",
            "/api/v1/testing/tick",
            json={
                "action": action,
                "ticks": ticks,
                "rate": rate,
                "wait": wait,
                "allow_mutations": allow_mutations,
            },
            error_context=f"Failed tick control action '{action}'",
        )
        return TickControlResponse.model_validate_json(resp.text)

    def inspect_mixins(
        self,
        target_class: str = "HandledScreen",
        mod_id: str | None = None,
    ) -> MixinInspectionResponse:
        """Inspect applied SpongeMixins on a target class in the live JVM."""
        params: dict[str, Any] = {"target": target_class}
        if mod_id:
            params["mod_id"] = mod_id
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/mixins",
            params=params,
            error_context=f"Failed to inspect mixins for '{target_class}'",
        )
        return MixinInspectionResponse.model_validate_json(resp.text)

    def get_live_errors(self, since_id: int = 0, limit: int = 50) -> LiveErrorsResponse:
        """Query deduplicated runtime errors & warnings captured by LiveLogSentinel."""
        resp = self._request(
            "GET",
            "/api/v1/diagnostics/errors",
            params={"since_id": since_id, "limit": limit},
            error_context="Failed to query live errors",
        )
        return LiveErrorsResponse.model_validate_json(resp.text)

    # ==================== Bridge 5.1 Live Creative Studio APIs ====================

    def get_studio_shader_status(self) -> StudioShaderStatusResponse:
        """Inspect live Iris shader pipeline, current pack, options, and parsed GLSL errors."""
        resp = self._request(
            "GET",
            "/api/v1/studio/shader/status",
            error_context="Failed to query Studio shader status",
        )
        return StudioShaderStatusResponse.model_validate_json(resp.text)

    def reload_studio_shader(
        self,
        pack_name: str | None = None,
        enabled: bool | None = None,
        options: dict[str, str] | None = None,
        reset_options: bool = False,
        allow_mutations: bool = True,
    ) -> StudioShaderReloadResponse:
        """Reload Iris shaderpack or option overrides on the render thread with structured GLSL diagnostics."""
        payload: dict[str, Any] = {
            "reset_options": reset_options,
            "allow_mutations": allow_mutations,
        }
        if pack_name is not None:
            payload["pack_name"] = pack_name
        if enabled is not None:
            payload["enabled"] = enabled
        if options:
            payload["options"] = options
        resp = self._request(
            "POST",
            "/api/v1/studio/shader/reload",
            json=payload,
            timeout=30.0,
            error_context="Failed to reload Studio shader",
        )
        return StudioShaderReloadResponse.model_validate_json(resp.text)

    def diff_studio_images(
        self,
        before_path: str,
        after_path: str,
        write_diff_image: bool = True,
        diff_output_path: str | None = None,
        pixel_threshold: int = 8,
    ) -> StudioImageDiffResponse:
        """Compute quantitative pixel/luma/clipping metrics and optional amplified diff overlay PNG."""
        payload: dict[str, Any] = {
            "before_path": before_path,
            "after_path": after_path,
            "write_diff_image": write_diff_image,
            "pixel_threshold": pixel_threshold,
        }
        if diff_output_path:
            payload["diff_output_path"] = diff_output_path
        resp = self._request(
            "POST",
            "/api/v1/studio/image/diff",
            json=payload,
            error_context="Failed to compute Studio image diff",
        )
        return StudioImageDiffResponse.model_validate_json(resp.text)

    def list_studio_packs(self) -> StudioPacksResponse:
        """List available and enabled resource packs and data packs along with their directories."""
        resp = self._request(
            "GET",
            "/api/v1/studio/packs",
            error_context="Failed to list Studio packs",
        )
        return StudioPacksResponse.model_validate_json(resp.text)

    def apply_studio_resourcepacks(
        self,
        enable: list[str] | None = None,
        disable: list[str] | None = None,
        reload: bool = True,
        allow_mutations: bool = True,
    ) -> StudioPackReloadResponse:
        """Enable/disable resource packs and trigger async-safe client resource reload."""
        resp = self._request(
            "POST",
            "/api/v1/studio/resourcepack/apply",
            json={
                "enable": enable or [],
                "disable": disable or [],
                "reload": reload,
                "allow_mutations": allow_mutations,
            },
            timeout=45.0,
            error_context="Failed to apply Studio resource packs",
        )
        return StudioPackReloadResponse.model_validate_json(resp.text)

    def reload_studio_datapacks(
        self,
        enable: list[str] | None = None,
        disable: list[str] | None = None,
        allow_mutations: bool = True,
    ) -> StudioPackReloadResponse:
        """Enable/disable integrated server data packs and execute /reload."""
        resp = self._request(
            "POST",
            "/api/v1/studio/datapack/reload",
            json={
                "enable": enable or [],
                "disable": disable or [],
                "allow_mutations": allow_mutations,
            },
            timeout=45.0,
            error_context="Failed to reload Studio data packs",
        )
        return StudioPackReloadResponse.model_validate_json(resp.text)

    # ==================== Bridge 4.1+ High-Level Intelligence APIs ====================

    def diagnose_environment(self, check_network: bool = True) -> DoctorReport:
        """Run complete Bridge Doctor toolchain and instance diagnostic."""
        from bridge_companion.bridge_doctor import BridgeDoctor

        doctor = BridgeDoctor(base_url=self.base_url, token=self.token)
        return doctor.diagnose(check_live_network=check_network)

    def repair_environment(self, targets: list[str] | None = None, dry_run: bool = False) -> RepairReport:
        """Apply safe non-destructive automatic repairs via Bridge Doctor."""
        from bridge_companion.bridge_doctor import BridgeDoctor

        doctor = BridgeDoctor(base_url=self.base_url, token=self.token)
        return doctor.repair(targets=targets, dry_run=dry_run)

    def analyze_root_cause(
        self,
        logs: list[str] | None = None,
        raw_stacktrace: str | None = None,
        recent_events: list[dict[str, Any]] | None = None,
        recent_packets: list[dict[str, Any]] | None = None,
        tick_diagnostics: dict[str, Any] | None = None,
        mod_trace: dict[str, Any] | None = None,
        git_diff_summary: str | None = None,
    ) -> RootCauseReport:
        """Analyze and correlate diagnostic sources into CONFIRMED, PROBABLE, or HYPOTHETICAL causes."""
        from bridge_companion.root_cause_analyzer import RootCauseAnalyzer

        analyzer = RootCauseAnalyzer()
        return analyzer.analyze(
            logs=logs,
            raw_stacktrace=raw_stacktrace,
            recent_events=recent_events,
            recent_packets=recent_packets,
            tick_diagnostics=tick_diagnostics,
            mod_trace=mod_trace,
            git_diff_summary=git_diff_summary,
        )

    def analyze_mod_conflicts(
        self,
        injections: list[MixinInjectionPoint] | None = None,
        event_handlers: list[dict[str, Any]] | None = None,
        registered_ids: list[str] | None = None,
    ) -> ConflictAnalysisReport:
        """Detect Mixin collisions, event handler race conditions, and registry duplicates."""
        from bridge_companion.mod_conflict_analyzer import ModConflictAnalyzer

        analyzer = ModConflictAnalyzer()
        return analyzer.run_full_audit(
            injections=injections,
            event_handlers=event_handlers,
            registered_ids=registered_ids,
        )

    def record_scenario(
        self,
        name: str,
        fixture: TestFixtureSetupRequest | None = None,
        actions: list[RecordedAction] | None = None,
        assertions: list[AssertionRequest] | None = None,
    ) -> ScenarioRecording:
        """Record deterministic scenario execution in quarantined test world."""
        from bridge_companion.record_replay import RecordReplayEngine

        engine = RecordReplayEngine(client=self)
        return engine.record_scenario(
            name=name,
            fixture=fixture,
            actions=actions or [],
            assertions=assertions,
        )

    def replay_scenario(
        self,
        recording_id: str,
        tolerance_ms: int = 150,
        strict_state_check: bool = True,
    ) -> ReplayReport:
        """Replay recorded scenario and detect non-determinism."""
        from bridge_companion.record_replay import RecordReplayEngine

        engine = RecordReplayEngine(client=self)
        return engine.replay_scenario(
            recording_id=recording_id,
            tolerance_ms=tolerance_ms,
            strict_state_check=strict_state_check,
        )

    def list_recorded_scenarios(self) -> list[dict[str, Any]]:
        """List all saved test scenario recordings."""
        from bridge_companion.record_replay import RecordReplayEngine

        engine = RecordReplayEngine(client=self)
        return engine.list_recordings()

    def generate_smart_tests(
        self,
        java_source_code: str,
        mod_id: str = "unknown_mod",
        file_path: str | None = None,
    ) -> TestGenerationReport:
        """Synthesize test cases from Java source code and Data Components."""
        from bridge_companion.smart_test_generator import SmartTestGenerator

        generator = SmartTestGenerator()
        return generator.generate_from_source(
            java_source_code=java_source_code,
            mod_id=mod_id,
            file_path=file_path,
        )

    def find_performance_regressions(
        self,
        baseline_profile: PerformanceProfile,
        target_profile: PerformanceProfile,
        custom_thresholds: dict[str, float] | None = None,
    ) -> RegressionAnalysisReport:
        """Compare frametimes, MSPT, TPS, and GC pauses between builds."""
        from bridge_companion.regression_finder import PerformanceRegressionFinder

        finder = PerformanceRegressionFinder()
        return finder.compare_profiles(
            baseline=baseline_profile,
            target=target_profile,
            custom_thresholds=custom_thresholds,
        )

    def store_evidence(
        self,
        claim: str,
        evidence_type: str,
        data: dict[str, Any],
        status: str = "CONFIRMED",
        git_commit: str | None = None,
        trace_id: str | None = None,
        snapshot_hash: str | None = None,
        evidence_id: str | None = None,
    ) -> Any:
        """Store verifiable empirical proof in Technical Memory."""
        from bridge_companion.technical_memory import TechnicalMemoryEngine

        engine = TechnicalMemoryEngine()
        return engine.store_evidence(
            claim=claim,
            evidence_type=evidence_type,
            data=data,
            status=status,
            git_commit=git_commit,
            trace_id=trace_id,
            snapshot_hash=snapshot_hash,
            evidence_id=evidence_id,
        )

    def query_technical_memory(
        self,
        query: str,
        evidence_type: str | None = None,
        limit: int = 50,
    ) -> list[Any]:
        """Query technical memory for previously verified facts and assertions."""
        from bridge_companion.technical_memory import TechnicalMemoryEngine

        engine = TechnicalMemoryEngine()
        return engine.query_evidence(query=query, evidence_type=evidence_type, limit=limit)
