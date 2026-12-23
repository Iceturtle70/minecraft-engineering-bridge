package net.engineeringbridge.world.perception;

public record ChunkLocationSummary(
    int chunkX,
    int chunkZ,
    boolean loaded
) {}
