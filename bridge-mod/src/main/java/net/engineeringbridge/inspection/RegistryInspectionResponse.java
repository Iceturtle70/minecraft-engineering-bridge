package net.engineeringbridge.inspection;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;

public record RegistryInspectionResponse(
    String registryId,
    int totalCount,
    int offset,
    int limit,
    boolean hasMore,
    List<RegistryEntrySummary> entries,
    PerceptionMetadata metadata
) {
    public static RegistryInspectionResponse of(
        String registryId,
        int totalCount,
        int offset,
        int limit,
        boolean hasMore,
        List<RegistryEntrySummary> entries,
        PerceptionMetadata metadata
    ) {
        return new RegistryInspectionResponse(
            registryId,
            totalCount,
            offset,
            limit,
            hasMore,
            entries != null ? List.copyOf(entries) : List.of(),
            metadata
        );
    }
}
