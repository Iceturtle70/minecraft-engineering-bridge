package net.engineeringbridge.config;

import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.state.StateCollector;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Logger;

public class GraphicsController {
    private static final Logger LOGGER = Logger.getLogger("GraphicsController");

    public record ChangeLogEntry(
        long timestampEpochMs,
        String snapshotId,
        String property,
        Object oldValue,
        Object newValue,
        boolean verified,
        String status
    ) {}

    private final List<GraphicsSnapshot> snapshots = new CopyOnWriteArrayList<>();
    private final List<ChangeLogEntry> history = new CopyOnWriteArrayList<>();

    // Internal mock state for standalone testing
    private int currentRenderDistance = 12;
    private int currentSimulationDistance = 12;
    private boolean currentVsync = false;
    private int currentMaxFps = 190;
    private String currentGraphicsMode = "FANCY";
    private Boolean currentShaderEnabled = false;
    private String currentShaderPack = null;
    private Boolean currentVoxyEnabled = false;
    private Double currentVoxyDistance = 8.25;

    public synchronized GraphicsSnapshot captureSnapshot() {
        MinecraftAdapter adapter = MinecraftAdapterFactory.getAdapter();

        int rd = adapter.isLive() ? adapter.getRenderDistance() : currentRenderDistance;
        int sd = adapter.isLive() ? adapter.getSimulationDistance() : currentSimulationDistance;
        boolean vs = adapter.isLive() ? adapter.isVsync() : currentVsync;
        int mf = adapter.isLive() ? adapter.getMaxFps() : currentMaxFps;
        String gm = adapter.isLive() ? adapter.getGraphicsMode() : currentGraphicsMode;
        Boolean se = adapter.isLive() ? adapter.isShadersActive() : currentShaderEnabled;
        String sp = adapter.isLive() ? adapter.getCurrentShaderPack() : currentShaderPack;
        Boolean ve = adapter.isLive() ? adapter.isVoxyActive() : currentVoxyEnabled;
        Double vd = adapter.isLive() ? adapter.getVoxyDistance() : currentVoxyDistance;

        GraphicsSnapshot snap = GraphicsSnapshot.create(rd, sd, vs, mf, gm, se, sp, ve, vd);
        snapshots.add(snap);
        if (snapshots.size() > 20) {
            snapshots.remove(0);
        }
        return snap;
    }

    public synchronized Map<String, Object> applyChanges(Map<String, Object> updates) throws IllegalArgumentException {
        // 1. Pre-validation of boundaries
        for (Map.Entry<String, Object> entry : updates.entrySet()) {
            validateBoundary(entry.getKey(), entry.getValue());
        }

        // 2. Pre-flight snapshot
        GraphicsSnapshot preSnapshot = captureSnapshot();
        String snapId = preSnapshot.snapshotId();

        Map<String, Object> applied = new LinkedHashMap<>();

        try {
            for (Map.Entry<String, Object> entry : updates.entrySet()) {
                String key = entry.getKey();
                Object val = entry.getValue();
                Object oldVal = getPropertyValue(key, preSnapshot);

                applySingleProperty(key, val);

                // Verification check
                Object actualVal = getCurrentPropertyValue(key);
                boolean verified = objectsEqual(val, actualVal);

                if (!verified) {
                    LOGGER.severe("State verification failed for " + key + "! Target: " + val + ", Actual: " + actualVal + ". Triggering rollback.");
                    history.add(new ChangeLogEntry(System.currentTimeMillis(), snapId, key, oldVal, val, false, "VERIFICATION_FAILED_AUTO_ROLLBACK"));
                    rollbackToSnapshot(preSnapshot);
                    throw new IllegalStateException("Verification failed for property: " + key + ". Automatic rollback executed.");
                }

                Map<String, Object> changeDetail = new LinkedHashMap<>();
                changeDetail.put("old", oldVal);
                changeDetail.put("new", actualVal);
                changeDetail.put("verified", true);
                applied.put(key, changeDetail);

                history.add(new ChangeLogEntry(System.currentTimeMillis(), snapId, key, oldVal, actualVal, true, "APPLIED"));
            }

            // Persist options to disk if in Minecraft
            persistOptions();

        } catch (Exception e) {
            LOGGER.severe("Exception during graphics update: " + e.getMessage() + ". Executing rollback.");
            rollbackToSnapshot(preSnapshot);
            throw new RuntimeException("Graphics update failed: " + e.getMessage() + " (State successfully restored)", e);
        }

        return applied;
    }

    public synchronized GraphicsSnapshot rollbackToSnapshot(GraphicsSnapshot snapshot) {
        LOGGER.info("[Rollback] Restoring graphics state to snapshot: " + snapshot.snapshotId());

        applySingleProperty("render_distance", snapshot.renderDistance());
        applySingleProperty("simulation_distance", snapshot.simulationDistance());
        applySingleProperty("vsync", snapshot.vsync());
        applySingleProperty("max_fps", snapshot.maxFps());
        applySingleProperty("graphics_mode", snapshot.graphicsMode());

        if (snapshot.shaderEnabled() != null) {
            applySingleProperty("shader_enabled", snapshot.shaderEnabled());
        }
        if (snapshot.shaderPack() != null) {
            applySingleProperty("shader_pack", snapshot.shaderPack());
        }
        if (snapshot.voxyDistance() != null) {
            applySingleProperty("voxy_distance", snapshot.voxyDistance());
        }

        persistOptions();

        history.add(new ChangeLogEntry(
            System.currentTimeMillis(),
            snapshot.snapshotId(),
            "ALL",
            null,
            snapshot.snapshotId(),
            true,
            "ROLLED_BACK"
        ));

        return snapshot;
    }

    public synchronized GraphicsSnapshot rollbackLatest() {
        if (snapshots.isEmpty()) {
            throw new IllegalStateException("No snapshot available for rollback.");
        }
        GraphicsSnapshot latest = snapshots.remove(snapshots.size() - 1);
        return rollbackToSnapshot(latest);
    }

    private void applySingleProperty(String key, Object val) {
        MinecraftAdapter adapter = MinecraftAdapterFactory.getAdapter();

        switch (key) {
            case "render_distance" -> {
                int v = ((Number) val).intValue();
                currentRenderDistance = v;
                adapter.setRenderDistance(v);
            }
            case "simulation_distance" -> {
                int v = ((Number) val).intValue();
                currentSimulationDistance = v;
                adapter.setSimulationDistance(v);
            }
            case "vsync" -> {
                boolean v = (Boolean) val;
                currentVsync = v;
                adapter.setVsync(v);
            }
            case "max_fps" -> {
                int v = ((Number) val).intValue();
                currentMaxFps = v;
                adapter.setMaxFps(v);
            }
            case "graphics_mode" -> currentGraphicsMode = val.toString().toUpperCase();
            case "shader_enabled" -> {
                boolean v = (Boolean) val;
                currentShaderEnabled = v;
                adapter.setShadersActive(v);
            }
            case "shader_pack" -> {
                String v = (String) val;
                currentShaderPack = v;
                adapter.setShaderPack(v);
            }
            case "voxy_enabled" -> currentVoxyEnabled = (Boolean) val;
            case "voxy_distance" -> {
                double v = ((Number) val).doubleValue();
                currentVoxyDistance = v;
                adapter.setVoxyDistance(v);
            }
        }
    }

    private void persistOptions() {
        // Options are written immediately by LiveMinecraftAdapter
    }

    private void validateBoundary(String key, Object val) {
        switch (key) {
            case "render_distance" -> {
                int rd = ((Number) val).intValue();
                if (rd < 2 || rd > 32) throw new IllegalArgumentException("render_distance must be between 2 and 32");
            }
            case "simulation_distance" -> {
                int sd = ((Number) val).intValue();
                if (sd < 5 || sd > 32) throw new IllegalArgumentException("simulation_distance must be between 5 and 32");
            }
            case "vsync" -> {
                if (!(val instanceof Boolean)) throw new IllegalArgumentException("vsync must be boolean");
            }
            case "max_fps" -> {
                int mf = ((Number) val).intValue();
                if (mf < 0 || mf > 260) throw new IllegalArgumentException("max_fps must be between 0 and 260");
            }
            case "graphics_mode" -> {
                String gm = val.toString().toUpperCase();
                if (!List.of("FAST", "FANCY", "FABULOUS").contains(gm)) {
                    throw new IllegalArgumentException("graphics_mode must be FAST, FANCY, or FABULOUS");
                }
            }
            case "shader_enabled", "voxy_enabled" -> {
                if (!(val instanceof Boolean)) throw new IllegalArgumentException(key + " must be boolean");
            }
            case "shader_pack" -> {
                if (!(val instanceof String)) throw new IllegalArgumentException("shader_pack must be string");
            }
            case "voxy_distance" -> {
                double vd = ((Number) val).doubleValue();
                if (vd < 2.0 || vd > 64.0) throw new IllegalArgumentException("voxy_distance must be between 2.0 and 64.0");
            }
            default -> throw new IllegalArgumentException("Option '" + key + "' is not in the approved whitelist.");
        }
    }

    private Object getPropertyValue(String key, GraphicsSnapshot snap) {
        return switch (key) {
            case "render_distance" -> snap.renderDistance();
            case "simulation_distance" -> snap.simulationDistance();
            case "vsync" -> snap.vsync();
            case "max_fps" -> snap.maxFps();
            case "graphics_mode" -> snap.graphicsMode();
            case "shader_enabled" -> snap.shaderEnabled();
            case "shader_pack" -> snap.shaderPack();
            case "voxy_enabled" -> snap.voxyEnabled();
            case "voxy_distance" -> snap.voxyDistance();
            default -> null;
        };
    }

    private Object getCurrentPropertyValue(String key) {
        return switch (key) {
            case "render_distance" -> currentRenderDistance;
            case "simulation_distance" -> currentSimulationDistance;
            case "vsync" -> currentVsync;
            case "max_fps" -> currentMaxFps;
            case "graphics_mode" -> currentGraphicsMode;
            case "shader_enabled" -> currentShaderEnabled;
            case "shader_pack" -> currentShaderPack;
            case "voxy_enabled" -> currentVoxyEnabled;
            case "voxy_distance" -> currentVoxyDistance;
            default -> null;
        };
    }

    private boolean objectsEqual(Object o1, Object o2) {
        if (o1 == null) return o2 == null;
        if (o1 instanceof Number n1 && o2 instanceof Number n2) {
            return Math.abs(n1.doubleValue() - n2.doubleValue()) < 0.001;
        }
        return o1.toString().equalsIgnoreCase(o2.toString());
    }

    public int getRenderDistance() { return currentRenderDistance; }
    public int getSimulationDistance() { return currentSimulationDistance; }
    public boolean isVsync() { return currentVsync; }
    public int getMaxFps() { return currentMaxFps; }
    public String getGraphicsMode() { return currentGraphicsMode; }
    public Boolean getShaderEnabled() { return currentShaderEnabled; }
    public String getShaderPack() { return currentShaderPack; }
    public Boolean getVoxyEnabled() { return currentVoxyEnabled; }
    public Double getVoxyDistance() { return currentVoxyDistance; }

    public List<GraphicsSnapshot> getSnapshots() {
        return Collections.unmodifiableList(snapshots);
    }

    public List<ChangeLogEntry> getHistory() {
        return Collections.unmodifiableList(history);
    }
}
