package net.engineeringbridge.snapshot;

import net.engineeringbridge.world.perception.ContainerSlotSummary;
import net.engineeringbridge.world.perception.EntityInspectionSummary;
import net.engineeringbridge.world.perception.PerceptionMetadata;
import net.engineeringbridge.world.perception.PlayerPerceptionSummary;

import java.util.List;
import java.util.Map;

public record TemporalStateSnapshot(
    String snapshotId,
    long timestamp,
    long tick,
    PlayerPerceptionSummary player,
    List<ContainerSlotSummary> inventory,
    List<EntityInspectionSummary> nearbyEntities,
    String activeScreenTitle,
    Map<String, String> extraMetrics,
    PerceptionMetadata metadata
) {
    public static TemporalStateSnapshot of(
        String snapshotId,
        long tick,
        PlayerPerceptionSummary player,
        List<ContainerSlotSummary> inventory,
        List<EntityInspectionSummary> entities,
        String screenTitle,
        Map<String, String> extra,
        String dimension
    ) {
        return new TemporalStateSnapshot(
            snapshotId != null ? snapshotId : "snap_" + tick + "_" + System.currentTimeMillis(),
            System.currentTimeMillis(),
            tick,
            player,
            inventory != null ? List.copyOf(inventory) : List.of(),
            entities != null ? List.copyOf(entities) : List.of(),
            screenTitle,
            extra != null ? Map.copyOf(extra) : Map.of(),
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "TEMPORAL_SNAPSHOT")
        );
    }
}
