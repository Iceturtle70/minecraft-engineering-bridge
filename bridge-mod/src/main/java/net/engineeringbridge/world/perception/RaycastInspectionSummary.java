package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.Position3D;

import java.util.List;

public record RaycastInspectionSummary(
    String hitType, // BLOCK, ENTITY, MISS
    Position3D hitPos,
    double distance,
    String hitFace,
    Position3D blockPos,
    BlockInspectionSummary block,
    EntityInspectionSummary entity,
    boolean insideBlock,
    List<Position3D> obstacles,
    PerceptionMetadata metadata
) {
    public static RaycastInspectionSummary miss(Position3D targetPos, double maxDist, String dimension) {
        return new RaycastInspectionSummary(
            "MISS",
            targetPos,
            maxDist,
            null,
            null,
            null,
            null,
            false,
            List.of(),
            PerceptionMetadata.verified(dimension, "CLIENT_LOCAL")
        );
    }
}
