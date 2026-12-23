package net.engineeringbridge.world.perception;

public record BoundingBoxSummary(
    double minX,
    double minY,
    double minZ,
    double maxX,
    double maxY,
    double maxZ
) {}
