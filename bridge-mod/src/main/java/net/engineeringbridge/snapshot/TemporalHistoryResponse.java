package net.engineeringbridge.snapshot;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;
import java.util.Map;

public record TemporalHistoryResponse(
    String timelineId,
    long startTick,
    long endTick,
    int snapshotsCount,
    List<TemporalStateSnapshot> snapshots,
    List<Map<String, String>> deltas,
    PerceptionMetadata metadata
) {
    public static TemporalHistoryResponse of(
        String timelineId,
        long startTick,
        long endTick,
        List<TemporalStateSnapshot> snapshots,
        List<Map<String, String>> deltas,
        PerceptionMetadata metadata
    ) {
        return new TemporalHistoryResponse(
            timelineId,
            startTick,
            endTick,
            snapshots != null ? snapshots.size() : 0,
            snapshots != null ? List.copyOf(snapshots) : List.of(),
            deltas != null ? List.copyOf(deltas) : List.of(),
            metadata
        );
    }
}
