package net.engineeringbridge.world.perception;

import java.util.List;

public record ObservationDiffSummary(
    String baseSnapshotId,
    String targetSnapshotId,
    long timestamp,
    int addedBlocksCount,
    int removedBlocksCount,
    int modifiedBlocksCount,
    List<BlockInspectionSummary> changedBlocks,
    int addedEntitiesCount,
    int removedEntitiesCount,
    List<EntityInspectionSummary> changedEntities,
    PerceptionMetadata metadata
) {}
