package net.engineeringbridge.gameplay;

public record TargetSummary(
    String targetType,
    Position3D blockPos,
    String blockId,
    String blockFace,
    String entityUuid,
    String entityType,
    String entityName,
    double distance
) {
    public static TargetSummary miss() {
        return new TargetSummary("MISS", null, null, null, null, null, null, 0.0);
    }
}
