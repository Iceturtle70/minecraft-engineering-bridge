package net.engineeringbridge.world;

import net.engineeringbridge.gameplay.Position3D;

/**
 * Summary of an in-memory world region & player checkpoint for deterministic instant rollback.
 */
public record WorldCheckpointSummary(
    String checkpointId,
    Position3D minPos,
    Position3D maxPos,
    int blockCount,
    int blockEntityCount,
    boolean includesPlayer,
    long createdTick,
    long timestampMs,
    boolean success,
    String error
) {
    public static WorldCheckpointSummary failed(String checkpointId, String error) {
        return new WorldCheckpointSummary(
            checkpointId, null, null, 0, 0, false, 0L, System.currentTimeMillis(), false, error
        );
    }
}
