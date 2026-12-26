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
    PerceptionMetadata metadata,
    String nbtSnbt,
    String nbtJson,
    String storageSource,
    String storageSide
) {
    public ContainerInspectionSummary(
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
        this(
            position,
            blockEntityType,
            customName,
            size,
            slots,
            cookTime,
            cookTimeTotal,
            burnTime,
            fuelTime,
            energyStored,
            energyMax,
            fluids,
            metadata,
            null,
            null,
            null,
            null
        );
    }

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
            PerceptionMetadata.notAccessible(dimension, reason),
            null,
            null,
            null,
            null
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
            PerceptionMetadata.notLoaded(dimension, "Chunk at container position is not loaded"),
            null,
            null,
            null,
            null
        );
    }
}
