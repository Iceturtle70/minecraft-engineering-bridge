package net.engineeringbridge.config;

import java.util.UUID;

public record GraphicsSnapshot(
    String snapshotId,
    long timestampEpochMs,
    int renderDistance,
    int simulationDistance,
    boolean vsync,
    int maxFps,
    String graphicsMode,
    Boolean shaderEnabled,
    String shaderPack,
    Boolean voxyEnabled,
    Double voxyDistance
) {
    public static GraphicsSnapshot create(
        int renderDistance,
        int simulationDistance,
        boolean vsync,
        int maxFps,
        String graphicsMode,
        Boolean shaderEnabled,
        String shaderPack,
        Boolean voxyEnabled,
        Double voxyDistance
    ) {
        return new GraphicsSnapshot(
            "snap-" + UUID.randomUUID().toString().substring(0, 8),
            System.currentTimeMillis(),
            renderDistance,
            simulationDistance,
            vsync,
            maxFps,
            graphicsMode,
            shaderEnabled,
            shaderPack,
            voxyEnabled,
            voxyDistance
        );
    }
}
