package net.engineeringbridge.inspection;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;
import java.util.Map;

public record ItemStackDiffSummary(
    boolean identical,
    int countDelta,
    int damageDelta,
    List<String> componentsAdded,
    List<String> componentsRemoved,
    List<String> componentsModified,
    Map<String, String> details,
    PerceptionMetadata metadata
) {
    public static ItemStackDiffSummary of(
        boolean identical,
        int countDelta,
        int damageDelta,
        List<String> added,
        List<String> removed,
        List<String> modified,
        Map<String, String> details,
        PerceptionMetadata metadata
    ) {
        return new ItemStackDiffSummary(
            identical,
            countDelta,
            damageDelta,
            added != null ? List.copyOf(added) : List.of(),
            removed != null ? List.copyOf(removed) : List.of(),
            modified != null ? List.copyOf(modified) : List.of(),
            details != null ? Map.copyOf(details) : Map.of(),
            metadata
        );
    }
}
