package net.engineeringbridge.adapter;

import net.engineeringbridge.gameplay.*;
import net.engineeringbridge.world.WorldActionResult;
import net.engineeringbridge.world.WorldSummary;
import net.engineeringbridge.world.perception.*;

import java.util.List;
import java.util.Map;

public interface MinecraftAdapter {
    boolean isLive();
    default String getAdapterType() {
        return isLive() ? "LIVE" : "MOCK";
    }
    String getMinecraftVersion();
    boolean inGame();
    String getWorldName();
    String getDimension();
    boolean isPaused();
    String getCurrentScreen();
    int getCurrentFps();
    int getWindowWidth();
    int getWindowHeight();

    int getRenderDistance();
    int getSimulationDistance();
    boolean isVsync();
    int getMaxFps();
    String getGraphicsMode();

    void setRenderDistance(int rd);
    void setSimulationDistance(int sd);
    void setVsync(boolean vsync);
    void setMaxFps(int maxFps);

    Boolean isShadersInstalled();
    Boolean isShadersActive();
    String getCurrentShaderPack();
    List<String> getAvailableShaderPacks();
    void setShadersActive(boolean active);
    void setShaderPack(String packName);

    Boolean isVoxyInstalled();
    Boolean isVoxyActive();
    Double getVoxyDistance();
    void setVoxyDistance(double distance);

    List<WorldSummary> listWorlds();
    WorldActionResult joinSingleplayer(String worldName);
    WorldActionResult joinMultiplayer(String serverAddress);
    WorldActionResult leaveWorld();
    boolean isWorldReady();

    // Autonomous Gameplay and Player Control API
    PlayerStateSummary getPlayerState();
    GameplayActionResult setPlayerLook(float yaw, float pitch);
    GameplayActionResult applyPlayerInput(float forward, float sideways, boolean jump, boolean sneak, boolean sprint, int durationMs);
    GameplayActionResult performPlayerAction(String action, String hand, int durationMs);
    GameplayActionResult equipItem(int sourceSlot, String destination);
    GameplayActionResult giveItem(String itemId, int count, String customName);
    GameplayActionResult giveItem(String itemId, int count, String customName, List<String> lore, Map<String, String> customData);
    GameplayActionResult damagePlayer(float amount, String damageType);
    GameplayActionResult setPlayerHealth(float health);
    GameplayActionResult executeCommand(String command);
    ScreenshotSummary captureScreenshot(String filenamePrefix);
    GameplayActionResult emergencyStop();

    // GUI & Mod Screen Control API
    GuiStateSummary getGuiState();
    GameplayActionResult openInventoryScreen();
    GameplayActionResult closeActiveScreen();
    GameplayActionResult clickGuiSlot(int slotId, int button, String actionType);
    GameplayActionResult clickGuiButton(int widgetIndex, String widgetLabel);
    GameplayActionResult writeGuiText(String text);

    // Extended World & Targeting API
    TargetSummary getTarget();
    GameplayActionResult lookAt(double x, double y, double z);
    GameplayActionResult mineBlock(int x, int y, int z, int durationMs);
    GameplayActionResult placeBlock(int x, int y, int z, String face);
    GameplayActionResult equipAccessory(int sourceSlot, String targetAccessorySlot);
    GameplayActionResult selectHotbarSlot(int slotIndex);

    // Chat-HUD & Input API
    List<net.engineeringbridge.telemetry.ChatRingBuffer.ChatEntry> getRecentChat(int limit, String query);
    GameplayActionResult pressKey(int keyCode, String keyName, int durationMs);

    // Autonomous World Perception & Spatial Intelligence API 3.0
    BlockInspectionSummary inspectBlock(int x, int y, int z);
    PerceptionPayloads.RegionScanResponse scanRegion(PerceptionPayloads.RegionScanRequest request);
    PerceptionPayloads.BlockSearchResponse searchBlocks(PerceptionPayloads.BlockSearchRequest request);
    PerceptionPayloads.BlockWatchResponse watchBlock(PerceptionPayloads.BlockWatchRequest request);
    ContainerInspectionSummary inspectContainer(int x, int y, int z);
    ContainerInspectionSummary inspectBlockEntity(int x, int y, int z);
    PerceptionPayloads.EntityScanResponse scanEntities(PerceptionPayloads.EntityScanRequest request);
    EntityInspectionSummary inspectEntity(String uuid);
    PerceptionPayloads.EntityTrackResponse trackEntity(PerceptionPayloads.EntityTrackRequest request);
    PerceptionPayloads.SpatialQueryResponse querySpatial(PerceptionPayloads.SpatialQueryRequest request);
    RaycastInspectionSummary queryRaycast(PerceptionPayloads.RaycastRequest request);
    PlayerPerceptionSummary getPlayerPerception();
    NavigationPathSummary inspectNavigation(PerceptionPayloads.NavigationRequest request);
    ObservationSnapshotSummary createObservationSnapshot(PerceptionPayloads.ObservationSnapshotRequest request);
    ObservationDiffSummary diffObservationSnapshots(PerceptionPayloads.ObservationDiffRequest request);

    // Bridge 4.0 Diagnostics & Instrumentation
    net.engineeringbridge.diagnostics.DiagnosticsPayloads.EventsQueryResponse queryEvents(net.engineeringbridge.diagnostics.DiagnosticsPayloads.EventsQueryRequest request);
    net.engineeringbridge.diagnostics.DiagnosticsPayloads.PacketTraceResponse queryPackets(String direction, String typeFilter, Integer limit);
    net.engineeringbridge.diagnostics.DiagnosticsPayloads.PacketTraceConfig setPacketTracingEnabled(boolean enabled);
    net.engineeringbridge.diagnostics.DiagnosticsPayloads.TickDiagnosticsResponse getTickDiagnostics(Integer sampleCount);

    // Bridge 4.0 Universal Data Component & Registry Inspection
    net.engineeringbridge.inspection.ItemStackInspectionSummary inspectItemStack(net.engineeringbridge.inspection.InspectionPayloads.ItemInspectRequest request);
    net.engineeringbridge.inspection.ItemStackDiffSummary diffItemStacks(net.engineeringbridge.inspection.InspectionPayloads.ItemDiffRequest request);
    net.engineeringbridge.inspection.RegistryInspectionResponse queryRegistry(net.engineeringbridge.inspection.InspectionPayloads.RegistryQueryRequest request);
    net.engineeringbridge.inspection.TagInspectionResponse queryTag(net.engineeringbridge.inspection.InspectionPayloads.TagQueryRequest request);

    // Bridge 4.0 Mod Interaction Tracer
    net.engineeringbridge.tracer.ModInteractionReport beginModTrace(String traceId, String actionName, String heldItem, String targetBlock);
    net.engineeringbridge.tracer.ModInteractionReport endModTrace(String traceId, java.util.List<String> worldChanges, java.util.List<String> toolTags);

    // Bridge 4.0 Deterministic Automated Test Harness
    net.engineeringbridge.testing.TestFixturePayloads.TestFixtureResult setupTestFixture(net.engineeringbridge.testing.TestFixturePayloads.TestFixtureSetupRequest request);
    net.engineeringbridge.testing.TestFixturePayloads.TestFixtureResult cleanupTestFixture(net.engineeringbridge.testing.TestFixturePayloads.TestFixtureCleanupRequest request);
    net.engineeringbridge.testing.AssertionPayloads.AssertionResult evaluateAssertion(net.engineeringbridge.testing.AssertionPayloads.AssertionRequest request);

    // Bridge 4.0 Temporal State Snapshots & Diffs
    net.engineeringbridge.snapshot.TemporalStateSnapshot captureTemporalSnapshot(String snapshotId);
    net.engineeringbridge.snapshot.TemporalHistoryResponse getTemporalHistory(Long sinceTick, Integer limit);
}
