package net.engineeringbridge.inspection;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;

public record TagInspectionResponse(
    String registryId,
    String tagId,
    int totalEntries,
    List<String> entries,
    PerceptionMetadata metadata
) {
    public static TagInspectionResponse of(String registryId, String tagId, List<String> entries, PerceptionMetadata meta) {
        return new TagInspectionResponse(
            registryId,
            tagId,
            entries != null ? entries.size() : 0,
            entries != null ? List.copyOf(entries) : List.of(),
            meta
        );
    }
}
