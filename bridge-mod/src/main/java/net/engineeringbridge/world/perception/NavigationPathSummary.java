package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.Position3D;

import java.util.List;

public record NavigationPathSummary(
    Position3D start,
    Position3D destination,
    boolean pathFound,
    List<Position3D> waypoints,
    List<String> hazardWarnings,
    double totalDistance,
    boolean requiresJump,
    boolean requiresClimb,
    boolean requiresSwim,
    int nodeCount,
    PerceptionMetadata metadata
) {
    public static NavigationPathSummary notFound(Position3D start, Position3D dest, String dimension, String reason) {
        return new NavigationPathSummary(
            start,
            dest,
            false,
            List.of(),
            List.of(reason),
            0.0,
            false,
            false,
            false,
            0,
            PerceptionMetadata.verified(dimension, "CLIENT_LOCAL")
        );
    }
}
