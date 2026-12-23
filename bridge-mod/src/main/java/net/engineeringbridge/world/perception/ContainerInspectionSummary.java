package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.Position3D;

import java.util.List;

public record ContainerInspectionSummary(
    Position3D position,
    String blockEntityType,
    String customName,
    int size,
    List<ContainerSlotSummary> slots,
    Integer cookTime,
    Integer cookTimeTotal,
    Integer burnTime,
    Integer fuelTime,
    Double energyStored,
    Double energyMax,
    List<FluidTankSummary> fluids,
    PerceptionMetadata metadata
) {
    public static ContainerInspectionSummary notAccessible(Position3D pos, String dimension, String reason) {
        return new ContainerInspectionSummary(
            pos,
            "unknown",
            null,
            0,
            List.of(),
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(),
            PerceptionMetadata.notAccessible(dimension, reason)
        );
    }

    public static ContainerInspectionSummary notLoaded(Position3D pos, String dimension) {
        return new ContainerInspectionSummary(
            pos,
            "unknown",
            null,
            0,
            List.of(),
            null,
            null,
            null,
            null,
            null,
            null,
            List.of(),
            PerceptionMetadata.notLoaded(dimension, "Chunk at container position is not loaded")
        );
    }
}
