"""High-level HTTP client for communicating with Minecraft Engineering Bridge Mod."""

from __future__ import annotations

import logging
from typing import TYPE_CHECKING, Any

if TYPE_CHECKING:
    from bridge_companion.bridge_doctor import DoctorReport, RepairReport
    from bridge_companion.mod_conflict_analyzer import ConflictAnalysisReport, MixinInjectionPoint
    from bridge_companion.record_replay import RecordedAction, ReplayReport, ScenarioRecording
    from bridge_companion.regression_finder import PerformanceProfile, RegressionAnalysisReport
    from bridge_companion.root_cause_analyzer import RootCauseReport
    from bridge_companion.smart_test_generator import TestGenerationReport

import httpx

from bridge_companion.gameplay_models import (
    CapabilitiesResponse,
    ChatResponse,
    EmergencyStopResponse,
    GameplayActionResponse,
    GuiState,
    Inventory,
    PlayerStateResponse,
    ScreenshotResponse,
    TargetInfo,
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
)
from bridge_companion.diagnostics_models import (
    BridgeEventRecord,
    EventQueryResponse,
    ModInteractionReport,
    PacketConfigResponse,
    PacketQueryResponse,
    TickDiagnosticsResponse,
)
from bridge_companion.inspection_models import (
    ItemStackDiffSummary,
    ItemStackInspectionSummary,
    RegistryInspectionResponse,
    TagInspectionResponse,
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
    """Synchronous client for Minecraft Engineering Bridge."""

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

    @staticmethod
    def _auto_discover_token() -> str | None:
        import os
        import pathlib

        env_tok = os.environ.get("BRIDGE_TOKEN")
        if env_tok:
            return env_tok.strip()

        candidate_paths = [
            pathlib.Path(os.environ.get("PRISMLAUNCHER_DATA_DIR", pathlib.Path.home() / "AppData" / "Roaming" / "PrismLauncher"))
            / "instances" / "1.21.1-engineering-test" / "minecraft" / "config" / ".bridge_token",
            pathlib.Path("./.bridge_token"),
        ]
        for p in candidate_paths:
            try:
                if p.is_file():
                    content = p.read_text(encoding="utf-8").strip()
                    if content:
                        logger.debug("Discovered bridge token from %s", p)
                        return content
            except Exception as e:  # noqa: BLE001
                logger.debug("Could not read token candidate from %s: %s", p, e)
        return None

    def _headers(self, requires_auth: bool = True) -> dict[str, str]:
        headers = {"Accept": "application/json"}
        if requires_auth and self.token:
            headers["X-Bridge-Token"] = self.token
        return headers

    def get_health(self) -> HealthResponse:
        """Fetch bridge health status (Open endpoint)."""
        url = f"{self.base_url}/api/v1/health"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=False))
                resp.raise_for_status()
                return HealthResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except Exception as e:
            raise BridgeClientError(f"Failed to connect to Bridge at {url}: {e}") from e

    def get_status(self) -> StatusResponse:
        """Fetch complete verified Minecraft and Bridge state (Level 1 Read-only)."""
        url = f"{self.base_url}/api/v1/status"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return StatusResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to fetch status from Bridge: {e}") from e

    def get_mods(self, query: str | None = None) -> ModsResponse:
        """Fetch list of all loaded mods with metadata, optionally filtered (Level 1 Read-only)."""
        url = f"{self.base_url}/api/v1/mods"
        if query:
            url += f"?q={httpx.URL(query).raw_path.decode() if isinstance(query, bytes) else str(query)}"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return ModsResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to fetch mods from Bridge: {e}") from e

    def get_frametimes(self, limit: int = 1000) -> FrametimesResponse:
        """Fetch recent frametime telemetry (Level 1 Read-only)."""
        url = f"{self.base_url}/api/v1/telemetry/frametimes?limit={limit}"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return FrametimesResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to fetch frametimes: {e}") from e

    def get_benchmark_session(self) -> dict[str, Any]:
        """Query current benchmark session phase and status."""
        url = f"{self.base_url}/api/v1/benchmark/session"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to query benchmark session: {e}") from e

    def post_benchmark_action(
        self, action: str, test_id: str | None = None
    ) -> dict[str, Any]:
        """Signal benchmark phase transition (START_WARMUP, START_RECORDING, STOP, RESET)."""
        url = f"{self.base_url}/api/v1/benchmark/session"
        payload = {"action": action, "test_id": test_id}
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(
                f"Failed to signal benchmark action '{action}': {e}"
            ) from e

    def update_graphics(self, settings: GraphicsUpdateRequest) -> CommandResponse:
        """Apply approved graphics settings (Level 2 Controlled Diagnosis)."""
        url = f"{self.base_url}/api/v1/config/graphics"
        payload = settings.model_dump(exclude_none=True)
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return CommandResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to update graphics settings: {e}") from e

    def rollback_graphics(self) -> dict[str, Any]:
        """Restore graphics settings from the most recent pre-flight snapshot."""
        url = f"{self.base_url}/api/v1/config/rollback"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json={})
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to rollback graphics: {e}") from e

    def get_snapshots(self) -> dict[str, Any]:
        """List all available pre-flight snapshots."""
        url = f"{self.base_url}/api/v1/config/snapshots"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to fetch snapshots: {e}") from e

    def start_jfr(
        self, name: str | None = None, preset: str = "profile"
    ) -> dict[str, Any]:
        """Start a Java Flight Recorder (JFR) profiling recording."""
        url = f"{self.base_url}/api/v1/profiler/jfr"
        payload = {"action": "START", "name": name, "preset": preset}
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to start JFR recording: {e}") from e

    def stop_jfr(self) -> dict[str, Any]:
        """Stop active JFR recording and dump .jfr file."""
        url = f"{self.base_url}/api/v1/profiler/jfr"
        payload = {"action": "STOP"}
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to stop JFR recording: {e}") from e

    def get_jfr_status(self) -> dict[str, Any]:
        """Query status of JFR profiler."""
        url = f"{self.base_url}/api/v1/profiler/jfr"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to query JFR status: {e}") from e

    def get_threads_diagnostics(self) -> dict[str, Any]:
        """Capture complete thread dump and deadlock analysis."""
        url = f"{self.base_url}/api/v1/diagnostics/threads"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to capture thread dump: {e}") from e

    def get_gc_diagnostics(self) -> dict[str, Any]:
        """Capture GC metrics and memory pool status."""
        url = f"{self.base_url}/api/v1/diagnostics/gc"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to capture GC diagnostics: {e}") from e

    def get_spark_diagnostics(self) -> dict[str, Any]:
        """Query spark profiler live statistics if installed."""
        url = f"{self.base_url}/api/v1/diagnostics/spark"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return resp.json()
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to query spark diagnostics: {e}") from e

    def get_worlds(self) -> WorldsResponse:
        """Enumerate local worlds and query active world status (Level 1 Read-only)."""
        url = f"{self.base_url}/api/v1/worlds"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return WorldsResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to fetch worlds: {e}") from e

    def join_world(
        self,
        world_name: str | None = None,
        server_address: str | None = None,
        wait_for_ready: bool = True,
        timeout_seconds: float = 30.0,
    ) -> WorldActionResponse:
        """Trigger automated world join (singleplayer or multiplayer) with optional readiness polling."""
        url = f"{self.base_url}/api/v1/world/join"
        payload = WorldJoinRequest(
            world_name=world_name, server_address=server_address
        ).model_dump(exclude_none=True)
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"

        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                action_resp = WorldActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to initiate world join: {e}") from e

        if wait_for_ready and not action_resp.is_ready:
            import time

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
        url = f"{self.base_url}/api/v1/world/leave"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json={})
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(
                        f"Authentication failed: {resp.text}"
                    )
                resp.raise_for_status()
                return WorldActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(
                f"HTTP error {e.response.status_code}: {e.response.text}"
            ) from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to disconnect from world: {e}") from e

    # --- Autonomous Gameplay & Player Control Methods ---

    def get_player_state(self) -> PlayerStateResponse:
        """Fetch real-time autonomous player state, inventory, and environment."""
        url = f"{self.base_url}/api/v1/gameplay/state"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return PlayerStateResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to fetch player state: {e}") from e

    def get_player_inventory(self) -> Inventory:
        """Fetch detailed inventory and equipment slots."""
        url = f"{self.base_url}/api/v1/gameplay/inventory"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return Inventory.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to fetch inventory: {e}") from e

    get_inventory = get_player_inventory

    def set_player_look(
        self, yaw: float, pitch: float, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Update player rotation / gaze angles."""
        url = f"{self.base_url}/api/v1/gameplay/look"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"yaw": yaw, "pitch": pitch, "allow_mutations": allow_mutations}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to set player look: {e}") from e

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
        url = f"{self.base_url}/api/v1/gameplay/input"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "forward": forward,
            "sideways": sideways,
            "jump": jump,
            "sneak": sneak,
            "sprint": sprint,
            "duration_ms": duration_ms,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to apply player input: {e}") from e

    def perform_player_action(
        self,
        action: str,
        hand: str = "MAIN_HAND",
        duration_ms: int = 100,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Execute action: USE, ATTACK, EAT, DROP, SWAP_HANDS, DOUBLE_JUMP."""
        url = f"{self.base_url}/api/v1/gameplay/action"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "action": action,
            "hand": hand,
            "duration_ms": duration_ms,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to perform action '{action}': {e}") from e

    def equip_item(
        self,
        source_slot: int,
        destination: str = "MAIN_HAND",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Equip an item from a source slot to a destination (e.g. MAIN_HAND, OFF_HAND, HEAD)."""
        url = f"{self.base_url}/api/v1/gameplay/inventory/equip"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "source_slot": source_slot,
            "destination": destination,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to equip item: {e}") from e

    def give_item(
        self,
        item_id: str,
        count: int = 1,
        custom_name: str | None = None,
        lore: list[str] | None = None,
        custom_data: dict[str, str] | None = None,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Grant an item for isolated testing."""
        url = f"{self.base_url}/api/v1/gameplay/inventory/give"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "item_id": item_id,
            "count": count,
            "custom_name": custom_name,
            "lore": lore or [],
            "custom_data": custom_data or {},
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to give item '{item_id}': {e}") from e

    def damage_player(
        self,
        amount: float,
        damage_type: str = "generic",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Inflict authoritative damage to test combat, armor, or emergency rescue mechanics."""
        url = f"{self.base_url}/api/v1/gameplay/damage"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "amount": amount,
            "damage_type": damage_type,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to damage player: {e}") from e

    def set_player_health(
        self,
        health: float,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Set player health directly under IntegratedServer authority."""
        url = f"{self.base_url}/api/v1/gameplay/health"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "health": health,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to set player health: {e}") from e

    def select_hotbar_slot(
        self, slot_index: int, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Select active player hotbar slot (0..8)."""
        url = f"{self.base_url}/api/v1/gameplay/inventory/hotbar"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"slot_index": slot_index, "allow_mutations": allow_mutations}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to select hotbar slot {slot_index}: {e}") from e

    def execute_command(
        self, command: str, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Execute a safe Minecraft gameplay test command."""
        url = f"{self.base_url}/api/v1/gameplay/command"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"command": command, "allow_mutations": allow_mutations}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to execute command '{command}': {e}") from e

    def capture_screenshot(
        self, filename_prefix: str = "bridge_capture"
    ) -> ScreenshotResponse:
        """Capture full visual frame directly from Minecraft framebuffer."""
        url = f"{self.base_url}/api/v1/gameplay/screenshot"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"filename_prefix": filename_prefix}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return ScreenshotResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to capture screenshot: {e}") from e

    def emergency_stop(self) -> EmergencyStopResponse:
        """Emergency stop: immediately halts and releases all keys and actions."""
        url = f"{self.base_url}/api/v1/gameplay/stop"
        headers = self._headers(requires_auth=True)
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json={})
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return EmergencyStopResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to execute emergency stop: {e}") from e

    def get_capabilities(self) -> CapabilitiesResponse:
        """Query the dynamic agent capability registry."""
        url = f"{self.base_url}/api/v1/capabilities"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return CapabilitiesResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to query capabilities: {e}") from e

    def get_gui_state(self) -> GuiState:
        """Query active screen, GUI slots, and interactive widgets."""
        url = f"{self.base_url}/api/v1/gameplay/gui"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GuiState.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to query GUI state: {e}") from e

    def open_gui(self, allow_mutations: bool = True) -> GameplayActionResponse:
        """Open player inventory screen."""
        url = f"{self.base_url}/api/v1/gameplay/gui/open"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"allow_mutations": allow_mutations}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to open GUI: {e}") from e

    def close_gui(self, allow_mutations: bool = True) -> GameplayActionResponse:
        """Close active GUI screen."""
        url = f"{self.base_url}/api/v1/gameplay/gui/close"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"allow_mutations": allow_mutations}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to close GUI: {e}") from e

    def click_gui_slot(
        self,
        slot_id: int,
        button: int = 0,
        action_type: str = "PICKUP",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Interact with a specific slot in the active ScreenHandler."""
        url = f"{self.base_url}/api/v1/gameplay/gui/slot"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "slot_id": slot_id,
            "button": button,
            "action_type": action_type,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to click GUI slot {slot_id}: {e}") from e

    def click_gui_button(
        self,
        widget_index: int = -1,
        widget_label: str | None = None,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Click an interactive widget/button on the active screen."""
        url = f"{self.base_url}/api/v1/gameplay/gui/button"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "widget_index": widget_index,
            "widget_label": widget_label,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to click GUI button: {e}") from e

    def write_gui_text(
        self, text: str, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Type text into focused edit box or text field."""
        url = f"{self.base_url}/api/v1/gameplay/gui/text"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"text": text, "allow_mutations": allow_mutations}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to write GUI text: {e}") from e

    def get_target(self) -> TargetInfo:
        """Query current targeted block or entity crosshair raycast."""
        url = f"{self.base_url}/api/v1/gameplay/target"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return TargetInfo.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to query target: {e}") from e

    def look_at(
        self, x: float, y: float, z: float, allow_mutations: bool = True
    ) -> GameplayActionResponse:
        """Direct camera pitch and yaw towards absolute 3D world coordinates."""
        url = f"{self.base_url}/api/v1/gameplay/look-at"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {"x": x, "y": y, "z": z, "allow_mutations": allow_mutations}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to look at coordinates: {e}") from e

    def mine_block(
        self,
        x: int,
        y: int,
        z: int,
        duration_ms: int = 500,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Mine block at coordinates via standard client interaction."""
        url = f"{self.base_url}/api/v1/gameplay/block/mine"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "x": x,
            "y": y,
            "z": z,
            "duration_ms": duration_ms,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to mine block: {e}") from e

    def place_block(
        self,
        x: int,
        y: int,
        z: int,
        face: str = "up",
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Place held block against target block face."""
        url = f"{self.base_url}/api/v1/gameplay/block/place"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "x": x,
            "y": y,
            "z": z,
            "face": face,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to place block: {e}") from e

    def equip_accessory(
        self,
        source_slot: int,
        accessory_slot: str,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Equip item from inventory into Accessories or Trinkets slot."""
        url = f"{self.base_url}/api/v1/gameplay/accessory/equip"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "source_slot": source_slot,
            "accessory_slot": accessory_slot,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to equip accessory: {e}") from e

    def get_chat(
        self,
        limit: int = 50,
        query: str | None = None,
    ) -> ChatResponse:
        """Retrieve recent in-game chat and HUD system messages."""
        url = f"{self.base_url}/api/v1/gameplay/chat"
        params: dict[str, Any] = {"limit": limit}
        if query:
            params["query"] = query
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params=params)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return ChatResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to retrieve chat messages: {e}") from e

    def press_key(
        self,
        key_code: int = 0,
        key_name: str | None = None,
        duration_ms: int = 100,
        allow_mutations: bool = True,
    ) -> GameplayActionResponse:
        """Inject direct key press into client (e.g. GLFW_KEY_K or key_name='K')."""
        url = f"{self.base_url}/api/v1/gameplay/key"
        headers = self._headers(requires_auth=True)
        headers["Content-Type"] = "application/json"
        payload = {
            "key_code": key_code,
            "key_name": key_name,
            "duration_ms": duration_ms,
            "allow_mutations": allow_mutations,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=headers, json=payload)
                if resp.status_code == 401:
                    raise BridgeAuthenticationError(f"Authentication failed: {resp.text}")
                resp.raise_for_status()
                return GameplayActionResponse.model_validate_json(resp.text)
        except httpx.HTTPStatusError as e:
            raise BridgeClientError(f"HTTP error {e.response.status_code}: {e.response.text}") from e
        except BridgeClientError:
            raise
        except Exception as e:
            raise BridgeClientError(f"Failed to press key: {e}") from e

    # ==============================================================
    # Autonomous World Perception & Spatial Intelligence API 3.0
    # ==============================================================

    def inspect_block(self, x: int, y: int, z: int) -> BlockInspection:
        """Inspect a single block and all its BlockState properties."""
        url = f"{self.base_url}/api/v1/world/block/inspect?x={x}&y={y}&z={z}"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                resp.raise_for_status()
                return BlockInspection.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to inspect block at ({x},{y},{z}): {e}") from e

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
        url = f"{self.base_url}/api/v1/world/region/scan"
        payload = {
            "min_x": min_x,
            "min_y": min_y,
            "min_z": min_z,
            "max_x": max_x,
            "max_y": max_y,
            "max_z": max_z,
            "include_air": include_air,
            "offset": offset,
            "limit": limit,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return RegionScanResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to scan region: {e}") from e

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
        url = f"{self.base_url}/api/v1/world/block/search"
        payload = {
            "origin_x": origin_x,
            "origin_y": origin_y,
            "origin_z": origin_z,
            "radius": radius,
            "block_id": block_id,
            "limit": limit,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return BlockSearchResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to search blocks: {e}") from e

    def watch_block(self, x: int, y: int, z: int, action: str = "CHECK") -> BlockWatchResponse:
        """Watch a coordinate for block change detection."""
        url = f"{self.base_url}/api/v1/world/block/watch"
        payload = {"x": x, "y": y, "z": z, "action": action}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return BlockWatchResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to watch block at ({x},{y},{z}): {e}") from e

    def inspect_container(self, x: int, y: int, z: int) -> ContainerInspection:
        """Inspect container block entity contents and progress."""
        url = f"{self.base_url}/api/v1/world/container/inspect?x={x}&y={y}&z={z}"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                resp.raise_for_status()
                return ContainerInspection.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to inspect container at ({x},{y},{z}): {e}") from e

    def inspect_block_entity(self, x: int, y: int, z: int) -> ContainerInspection:
        """Inspect block entity details."""
        url = f"{self.base_url}/api/v1/world/block-entity/inspect?x={x}&y={y}&z={z}"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                resp.raise_for_status()
                return ContainerInspection.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to inspect block entity at ({x},{y},{z}): {e}") from e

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
        url = f"{self.base_url}/api/v1/world/entity/scan"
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

        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return EntityScanResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to scan entities: {e}") from e

    def inspect_entity(self, uuid: str) -> EntityInspection:
        """Inspect detailed attributes of a specific entity by UUID."""
        url = f"{self.base_url}/api/v1/world/entity/inspect?uuid={uuid}"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                resp.raise_for_status()
                return EntityInspection.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to inspect entity {uuid}: {e}") from e

    def track_entity(self, uuid: str) -> EntityTrackResponse:
        """Track entity position, motion, and status changes."""
        url = f"{self.base_url}/api/v1/world/entity/track"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json={"uuid": uuid})
                resp.raise_for_status()
                return EntityTrackResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to track entity {uuid}: {e}") from e

    def query_spatial(
        self,
        origin_x: int,
        origin_y: int,
        origin_z: int,
        radius: int = 8,
        check_walkable: bool = True,
    ) -> SpatialQueryResponse:
        """Query spatial voxels, solid/air counts, hazards, and walkable clearance."""
        url = f"{self.base_url}/api/v1/world/spatial/query"
        payload = {
            "origin_x": origin_x,
            "origin_y": origin_y,
            "origin_z": origin_z,
            "radius": radius,
            "check_walkable": check_walkable,
        }
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return SpatialQueryResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to query spatial: {e}") from e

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
        url = f"{self.base_url}/api/v1/world/raycast/query"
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

        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return RaycastInspection.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to query raycast: {e}") from e

    def get_player_perception(self) -> PlayerPerception:
        """Read full player perception, gaze vector, crosshair target, and reachability."""
        url = f"{self.base_url}/api/v1/player/perception"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True))
                resp.raise_for_status()
                return PlayerPerception.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to get player perception: {e}") from e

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
        url = f"{self.base_url}/api/v1/world/navigation/inspect"
        payload: dict[str, Any] = {
            "dest_x": dest_x,
            "dest_y": dest_y,
            "dest_z": dest_z,
        }
        if start_x is not None and start_y is not None and start_z is not None:
            payload["start_x"] = start_x
            payload["start_y"] = start_y
            payload["start_z"] = start_z

        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return NavigationPath.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to inspect navigation: {e}") from e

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
        url = f"{self.base_url}/api/v1/world/observation/snapshot"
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

        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return ObservationSnapshot.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to create observation snapshot: {e}") from e

    def diff_observation_snapshots(
        self,
        base_snapshot_id: str,
        target_snapshot_id: str | None = None,
    ) -> ObservationDiff:
        """Compute delta between base snapshot and target snapshot or current world."""
        url = f"{self.base_url}/api/v1/world/observation/diff"
        payload: dict[str, Any] = {"base_snapshot_id": base_snapshot_id}
        if target_snapshot_id:
            payload["target_snapshot_id"] = target_snapshot_id

        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return ObservationDiff.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to diff observation snapshots: {e}") from e

    # --- Bridge 4.0 Diagnostics & Tracing Endpoints ---

    def query_events(
        self,
        event_type: str | None = None,
        correlation_id: str | None = None,
        since_tick: int | None = None,
        limit: int = 100,
    ) -> EventQueryResponse:
        """Query diagnostic event ring buffer with filters."""
        url = f"{self.base_url}/api/v1/diagnostics/events"
        params: dict[str, Any] = {"limit": limit}
        if event_type:
            params["type"] = event_type
        if correlation_id:
            params["correlationId"] = correlation_id
        if since_tick is not None:
            params["sinceTick"] = since_tick
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params=params)
                resp.raise_for_status()
                return EventQueryResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to query events: {e}") from e

    def query_packets(
        self,
        direction: str | None = None,
        packet_type: str | None = None,
        limit: int = 100,
    ) -> PacketQueryResponse:
        """Query packet trace ring buffer."""
        url = f"{self.base_url}/api/v1/diagnostics/packets"
        params: dict[str, Any] = {"limit": limit}
        if direction:
            params["direction"] = direction
        if packet_type:
            params["type"] = packet_type
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params=params)
                resp.raise_for_status()
                return PacketQueryResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to query packets: {e}") from e

    def set_packet_tracing(self, enabled: bool) -> PacketConfigResponse:
        """Configure packet tracing on or off."""
        url = f"{self.base_url}/api/v1/diagnostics/packets/config"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json={"enabled": enabled})
                resp.raise_for_status()
                return PacketConfigResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to configure packet tracing: {e}") from e

    def get_tick_diagnostics(self, samples: int = 60) -> TickDiagnosticsResponse:
        """Query tick diagnostics including MSPT, TPS, and scheduler counts."""
        url = f"{self.base_url}/api/v1/diagnostics/ticks"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params={"samples": samples})
                resp.raise_for_status()
                return TickDiagnosticsResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to get tick diagnostics: {e}") from e

    def begin_mod_trace(
        self,
        trace_id: str,
        action_name: str,
        held_item: str | None = None,
        target_block: str | None = None,
    ) -> ModInteractionReport:
        """Initiate mod interaction trace session."""
        url = f"{self.base_url}/api/v1/diagnostics/tracer/begin"
        payload: dict[str, Any] = {"traceId": trace_id, "actionName": action_name}
        if held_item:
            payload["heldItem"] = held_item
        if target_block:
            payload["targetBlock"] = target_block
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return ModInteractionReport.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to begin mod trace: {e}") from e

    def end_mod_trace(self, trace_id: str) -> ModInteractionReport:
        """End mod interaction trace and return verified interaction report."""
        url = f"{self.base_url}/api/v1/diagnostics/tracer/end"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json={"traceId": trace_id})
                resp.raise_for_status()
                return ModInteractionReport.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to end mod trace: {e}") from e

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
        url = f"{self.base_url}/api/v1/inspect/item"
        params: dict[str, Any] = {"targetSlot": target_slot}
        if container_slot is not None:
            params["containerSlot"] = container_slot
        if container_x is not None:
            params["containerX"] = container_x
        if container_y is not None:
            params["containerY"] = container_y
        if container_z is not None:
            params["containerZ"] = container_z
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params=params)
                resp.raise_for_status()
                return ItemStackInspectionSummary.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to inspect item: {e}") from e

    def diff_item_stacks(
        self,
        base_slot: str = "MAIN_HAND",
        target_slot: str = "OFF_HAND",
    ) -> ItemStackDiffSummary:
        """Diff two item stacks by data components and properties."""
        url = f"{self.base_url}/api/v1/inspect/item/diff"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(
                    url,
                    headers=self._headers(requires_auth=True),
                    json={"baseSlot": base_slot, "targetSlot": target_slot},
                )
                resp.raise_for_status()
                return ItemStackDiffSummary.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to diff item stacks: {e}") from e

    def query_registry(
        self,
        registry_id: str = "minecraft:item",
        namespace_filter: str | None = None,
        search_filter: str | None = None,
        offset: int = 0,
        limit: int = 50,
    ) -> RegistryInspectionResponse:
        """Query entries in a dynamic Minecraft registry."""
        url = f"{self.base_url}/api/v1/inspect/registry"
        params: dict[str, Any] = {"registryId": registry_id, "offset": offset, "limit": limit}
        if namespace_filter:
            params["namespaceFilter"] = namespace_filter
        if search_filter:
            params["searchFilter"] = search_filter
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params=params)
                resp.raise_for_status()
                return RegistryInspectionResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to query registry: {e}") from e

    def query_tag(
        self,
        registry_id: str = "minecraft:item",
        tag_id: str = "minecraft:axes",
    ) -> TagInspectionResponse:
        """Query entries in a registry tag."""
        url = f"{self.base_url}/api/v1/inspect/tag"
        params: dict[str, Any] = {"registryId": registry_id, "tagId": tag_id}
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params=params)
                resp.raise_for_status()
                return TagInspectionResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to query tag: {e}") from e

    # --- Bridge 4.0 Deterministic Testing & Snapshots ---

    def setup_test_fixture(self, request: TestFixtureSetupRequest) -> TestFixtureResult:
        """Set up test fixtures in the game environment."""
        url = f"{self.base_url}/api/v1/testing/fixture/setup"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(
                    url,
                    headers=self._headers(requires_auth=True),
                    content=request.model_dump_json(by_alias=True),
                )
                resp.raise_for_status()
                return TestFixtureResult.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to setup test fixture: {e}") from e

    def cleanup_test_fixture(self, request: TestFixtureCleanupRequest) -> TestFixtureResult:
        """Clean up test fixtures from the game environment."""
        url = f"{self.base_url}/api/v1/testing/fixture/cleanup"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(
                    url,
                    headers=self._headers(requires_auth=True),
                    content=request.model_dump_json(by_alias=True),
                )
                resp.raise_for_status()
                return TestFixtureResult.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to cleanup test fixture: {e}") from e

    def evaluate_assertion(self, request: AssertionRequest) -> AssertionResult:
        """Evaluate a deterministic assertion against game state or deltas."""
        url = f"{self.base_url}/api/v1/testing/assert"
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(
                    url,
                    headers=self._headers(requires_auth=True),
                    content=request.model_dump_json(by_alias=True),
                )
                resp.raise_for_status()
                return AssertionResult.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to evaluate assertion: {e}") from e

    def capture_temporal_snapshot(self, snapshot_id: str | None = None) -> TemporalStateSnapshot:
        """Capture deep multi-subsystem temporal snapshot."""
        url = f"{self.base_url}/api/v1/testing/snapshot"
        payload: dict[str, Any] = {}
        if snapshot_id:
            payload["snapshotId"] = snapshot_id
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.post(url, headers=self._headers(requires_auth=True), json=payload)
                resp.raise_for_status()
                return TemporalStateSnapshot.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to capture temporal snapshot: {e}") from e

    def get_temporal_history(
        self,
        since_tick: int | None = None,
        limit: int = 50,
    ) -> TemporalHistoryResponse:
        """Retrieve temporal snapshot timeline and deltas."""
        url = f"{self.base_url}/api/v1/testing/history"
        params: dict[str, Any] = {"limit": limit}
        if since_tick is not None:
            params["sinceTick"] = since_tick
        try:
            with httpx.Client(timeout=self.timeout) as client:
                resp = client.get(url, headers=self._headers(requires_auth=True), params=params)
                resp.raise_for_status()
                return TemporalHistoryResponse.model_validate_json(resp.text)
        except Exception as e:
            raise BridgeClientError(f"Failed to get temporal history: {e}") from e

    # ==================== Bridge 4.1 High-Level Intelligence APIs ====================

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
