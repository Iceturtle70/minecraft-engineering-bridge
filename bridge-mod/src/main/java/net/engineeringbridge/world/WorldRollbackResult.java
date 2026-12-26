package net.engineeringbridge.world;

/**
 * Result of restoring an in-memory world region & player checkpoint.
 */
public record WorldRollbackResult(
    boolean success,
    String checkpointId,
    int restoredBlocks,
    int restoredBlockEntities,
    boolean restoredPlayer,
    int removedEntities,
    long durationMs,
    String error
) {
    public static WorldRollbackResult failed(String checkpointId, String error) {
        return new WorldRollbackResult(false, checkpointId, 0, 0, false, 0, 0L, error);
    }
}
