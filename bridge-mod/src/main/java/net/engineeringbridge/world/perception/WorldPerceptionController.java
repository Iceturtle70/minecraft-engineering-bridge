package net.engineeringbridge.world.perception;

import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;

import java.util.logging.Level;
import java.util.logging.Logger;

public class WorldPerceptionController {
    private static final Logger LOGGER = Logger.getLogger("WorldPerceptionController");
    private final MinecraftAdapter adapter;

    public WorldPerceptionController() {
        this(MinecraftAdapterFactory.getAdapter());
    }

    public WorldPerceptionController(MinecraftAdapter adapter) {
        this.adapter = adapter;
    }

    public MinecraftAdapter getAdapter() {
        return adapter;
    }

    public BlockInspectionSummary inspectBlock(int x, int y, int z) {
        try {
            return adapter.inspectBlock(x, y, z);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error inspecting block at (" + x + "," + y + "," + z + "): " + e.getMessage(), e);
            return BlockInspectionSummary.notLoaded(x, y, z, adapter.getDimension());
        }
    }

    public PerceptionPayloads.RegionScanResponse scanRegion(PerceptionPayloads.RegionScanRequest request) {
        try {
            // Safety bounds: clamp volume
            int minX = Math.min(request.minX(), request.maxX());
            int maxX = Math.max(request.minX(), request.maxX());
            int minY = Math.max(-64, Math.min(request.minY(), request.maxY()));
            int maxY = Math.min(320, Math.max(request.minY(), request.maxY()));
            int minZ = Math.min(request.minZ(), request.maxZ());
            int maxZ = Math.max(request.minZ(), request.maxZ());

            int limit = request.limit() > 0 ? Math.min(request.limit(), 4096) : 1024;
            int offset = Math.max(0, request.offset());

            PerceptionPayloads.RegionScanRequest boundedReq = new PerceptionPayloads.RegionScanRequest(
                minX, minY, minZ, maxX, maxY, maxZ,
                request.includeAir(),
                request.filterBlockIds(),
                offset,
                limit
            );
            return adapter.scanRegion(boundedReq);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error scanning region: " + e.getMessage(), e);
            return new PerceptionPayloads.RegionScanResponse(
                0, 0, false, false, 0, java.util.List.of(),
                PerceptionMetadata.error("Region scan failed: " + e.getMessage())
            );
        }
    }

    public PerceptionPayloads.BlockSearchResponse searchBlocks(PerceptionPayloads.BlockSearchRequest request) {
        try {
            int radius = Math.min(Math.max(1, request.radius()), 64);
            int limit = request.limit() > 0 ? Math.min(request.limit(), 256) : 64;
            PerceptionPayloads.BlockSearchRequest bounded = new PerceptionPayloads.BlockSearchRequest(
                request.originX(), request.originY(), request.originZ(),
                radius, request.blockId(), request.blockIds(), limit
            );
            return adapter.searchBlocks(bounded);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error searching blocks: " + e.getMessage(), e);
            return new PerceptionPayloads.BlockSearchResponse(
                0, java.util.List.of(), PerceptionMetadata.error("Block search failed: " + e.getMessage())
            );
        }
    }

    public PerceptionPayloads.BlockWatchResponse watchBlock(PerceptionPayloads.BlockWatchRequest request) {
        try {
            return adapter.watchBlock(request);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error watching block: " + e.getMessage(), e);
            return new PerceptionPayloads.BlockWatchResponse(
                request.x(), request.y(), request.z(), false, null, null, null,
                PerceptionMetadata.error("Block watch failed: " + e.getMessage())
            );
        }
    }

    public ContainerInspectionSummary inspectContainer(int x, int y, int z) {
        return inspectContainer(x, y, z, null, false);
    }

    public ContainerInspectionSummary inspectContainer(int x, int y, int z, String side, boolean includeNbt) {
        try {
            return adapter.inspectContainer(x, y, z, side, includeNbt);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error inspecting container at (" + x + "," + y + "," + z + "): " + e.getMessage(), e);
            return ContainerInspectionSummary.notAccessible(new net.engineeringbridge.gameplay.Position3D(x, y, z), adapter.getDimension(), e.getMessage());
        }
    }

    public ContainerInspectionSummary inspectBlockEntity(int x, int y, int z) {
        return inspectBlockEntity(x, y, z, null);
    }

    public ContainerInspectionSummary inspectBlockEntity(int x, int y, int z, String side) {
        try {
            return adapter.inspectBlockEntity(x, y, z, side);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error inspecting block entity at (" + x + "," + y + "," + z + "): " + e.getMessage(), e);
            return ContainerInspectionSummary.notAccessible(new net.engineeringbridge.gameplay.Position3D(x, y, z), adapter.getDimension(), e.getMessage());
        }
    }

    public PerceptionPayloads.EntityScanResponse scanEntities(PerceptionPayloads.EntityScanRequest request) {
        try {
            return adapter.scanEntities(request);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error scanning entities: " + e.getMessage(), e);
            return new PerceptionPayloads.EntityScanResponse(
                0, java.util.List.of(), PerceptionMetadata.error("Entity scan failed: " + e.getMessage())
            );
        }
    }

    public EntityInspectionSummary inspectEntity(String uuid) {
        try {
            return adapter.inspectEntity(uuid);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error inspecting entity " + uuid + ": " + e.getMessage(), e);
            return null;
        }
    }

    public PerceptionPayloads.EntityTrackResponse trackEntity(PerceptionPayloads.EntityTrackRequest request) {
        try {
            return adapter.trackEntity(request);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error tracking entity " + request.uuid() + ": " + e.getMessage(), e);
            return new PerceptionPayloads.EntityTrackResponse(
                request.uuid(), false, false, null, null, 0.0, null,
                PerceptionMetadata.error("Entity track failed: " + e.getMessage())
            );
        }
    }

    public PerceptionPayloads.SpatialQueryResponse querySpatial(PerceptionPayloads.SpatialQueryRequest request) {
        try {
            int radius = Math.min(Math.max(1, request.radius()), 32);
            PerceptionPayloads.SpatialQueryRequest bounded = new PerceptionPayloads.SpatialQueryRequest(
                request.originX(), request.originY(), request.originZ(), radius, request.checkWalkable()
            );
            return adapter.querySpatial(bounded);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error querying spatial: " + e.getMessage(), e);
            return new PerceptionPayloads.SpatialQueryResponse(
                new net.engineeringbridge.gameplay.Position3D(request.originX(), request.originY(), request.originZ()),
                request.radius(), 0, 0, 0, java.util.List.of(),
                PerceptionMetadata.error("Spatial query failed: " + e.getMessage())
            );
        }
    }

    public RaycastInspectionSummary queryRaycast(PerceptionPayloads.RaycastRequest request) {
        try {
            return adapter.queryRaycast(request);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error querying raycast: " + e.getMessage(), e);
            return RaycastInspectionSummary.miss(request.origin(), request.maxDistance() != null ? request.maxDistance() : 20.0, adapter.getDimension());
        }
    }

    public PlayerPerceptionSummary getPlayerPerception() {
        try {
            return adapter.getPlayerPerception();
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error getting player perception: " + e.getMessage(), e);
            return null;
        }
    }

    public NavigationPathSummary inspectNavigation(PerceptionPayloads.NavigationRequest request) {
        try {
            return adapter.inspectNavigation(request);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error inspecting navigation: " + e.getMessage(), e);
            return NavigationPathSummary.notFound(request.start(), request.destination(), adapter.getDimension(), e.getMessage());
        }
    }

    public ObservationSnapshotSummary createObservationSnapshot(PerceptionPayloads.ObservationSnapshotRequest request) {
        try {
            return adapter.createObservationSnapshot(request);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error creating snapshot: " + e.getMessage(), e);
            return null;
        }
    }

    public ObservationDiffSummary diffObservationSnapshots(PerceptionPayloads.ObservationDiffRequest request) {
        try {
            return adapter.diffObservationSnapshots(request);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Error diffing snapshots: " + e.getMessage(), e);
            return null;
        }
    }

    public net.engineeringbridge.world.WorldCheckpointSummary createWorldCheckpoint(
        String checkpointId,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        boolean includePlayer
    ) {
        int x1 = Math.min(minX, maxX);
        int x2 = Math.max(minX, maxX);
        int y1 = Math.max(-64, Math.min(minY, maxY));
        int y2 = Math.min(320, Math.max(minY, maxY));
        int z1 = Math.min(minZ, maxZ);
        int z2 = Math.max(minZ, maxZ);
        long volume = (long) (x2 - x1 + 1) * (y2 - y1 + 1) * (z2 - z1 + 1);
        if (volume > 32768L) {
            return net.engineeringbridge.world.WorldCheckpointSummary.failed(
                checkpointId,
                "Checkpoint bounding box too large (" + volume + " > 32768 blocks)"
            );
        }
        return adapter.createWorldCheckpoint(checkpointId, x1, y1, z1, x2, y2, z2, includePlayer);
    }

    public net.engineeringbridge.world.WorldRollbackResult rollbackWorldCheckpoint(String checkpointId) {
        if (checkpointId == null || checkpointId.isBlank()) {
            return net.engineeringbridge.world.WorldRollbackResult.failed("", "Missing required checkpoint_id");
        }
        return adapter.rollbackWorldCheckpoint(checkpointId.trim());
    }

    public java.util.List<net.engineeringbridge.world.WorldCheckpointSummary> listWorldCheckpoints() {
        return adapter.listWorldCheckpoints();
    }
}
