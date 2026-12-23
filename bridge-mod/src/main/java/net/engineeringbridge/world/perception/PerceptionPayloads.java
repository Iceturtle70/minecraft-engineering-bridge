package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.Position3D;

import java.util.List;

public class PerceptionPayloads {

    public record RegionScanRequest(
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        boolean includeAir,
        List<String> filterBlockIds,
        int offset,
        int limit
    ) {
        public static RegionScanRequest box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            return new RegionScanRequest(minX, minY, minZ, maxX, maxY, maxZ, false, null, 0, 1024);
        }

        public static RegionScanRequest radius(int originX, int originY, int originZ, int radius) {
            return new RegionScanRequest(
                originX - radius, originY - radius, originZ - radius,
                originX + radius, originY + radius, originZ + radius,
                false, null, 0, 1024
            );
        }
    }

    public record RegionScanResponse(
        int totalScanned,
        int returnedCount,
        boolean truncated,
        boolean hasMore,
        int nextOffset,
        List<BlockInspectionSummary> blocks,
        PerceptionMetadata metadata
    ) {}

    public record BlockSearchRequest(
        int originX, int originY, int originZ,
        int radius,
        String blockId,
        List<String> blockIds,
        int limit
    ) {}

    public record BlockSearchResponse(
        int totalFound,
        List<BlockInspectionSummary> matches,
        PerceptionMetadata metadata
    ) {}

    public record EntityScanRequest(
        Double originX, Double originY, Double originZ,
        Double radius,
        String category,
        String entityType,
        Integer limit
    ) {}

    public record EntityScanResponse(
        int totalFound,
        List<EntityInspectionSummary> entities,
        PerceptionMetadata metadata
    ) {}

    public record EntityTrackRequest(
        String uuid
    ) {}

    public record EntityTrackResponse(
        String uuid,
        boolean tracked,
        boolean isAlive,
        Position3D position,
        Position3D velocity,
        double distanceToPlayer,
        EntityInspectionSummary entity,
        PerceptionMetadata metadata
    ) {}

    public record RaycastRequest(
        Position3D origin,
        Position3D direction,
        Double maxDistance,
        Boolean includeFluids,
        Boolean includeEntities
    ) {}

    public record SpatialQueryRequest(
        int originX, int originY, int originZ,
        int radius,
        boolean checkWalkable
    ) {}

    public record SpatialQueryResponse(
        Position3D origin,
        int radius,
        int solidCount,
        int airCount,
        int hazardCount,
        List<NavigationNodeSummary> nodes,
        PerceptionMetadata metadata
    ) {}

    public record NavigationRequest(
        Position3D start,
        Position3D destination,
        Integer maxNodes,
        Boolean allowJump,
        Boolean allowClimb,
        Boolean allowSwim
    ) {}

    public record BlockWatchRequest(
        int x, int y, int z,
        String action // "REGISTER", "UNREGISTER", "CHECK"
    ) {}

    public record BlockWatchResponse(
        int x, int y, int z,
        boolean hasChanged,
        String previousBlockId,
        String currentBlockId,
        BlockInspectionSummary currentBlock,
        PerceptionMetadata metadata
    ) {}

    public record ObservationSnapshotRequest(
        int minX, int minY, int minZ,
        int maxX, int maxY, int maxZ,
        String customId
    ) {}

    public record ObservationDiffRequest(
        String baseSnapshotId,
        String targetSnapshotId,
        Integer minX, Integer minY, Integer minZ,
        Integer maxX, Integer maxY, Integer maxZ
    ) {}
}
