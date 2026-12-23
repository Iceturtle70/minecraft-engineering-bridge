package net.engineeringbridge.world.perception;

import java.util.List;

public record ObservationSnapshotSummary(
    String snapshotId,
    long timestamp,
    String dimension,
    BoundingBoxSummary boundingBox,
    int blockCount,
    int entityCount,
    List<BlockInspectionSummary> blocks,
    List<EntityInspectionSummary> entities,
    String contentHash,
    PerceptionMetadata metadata
) {}
