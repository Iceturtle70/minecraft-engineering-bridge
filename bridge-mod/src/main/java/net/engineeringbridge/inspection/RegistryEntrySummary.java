package net.engineeringbridge.inspection;

import java.util.List;

public record RegistryEntrySummary(
    String registryId,
    String entryId,
    String namespace,
    boolean isDefault,
    List<String> tags
) {
    public static RegistryEntrySummary of(String registryId, String entryId, String namespace, boolean isDefault, List<String> tags) {
        return new RegistryEntrySummary(
            registryId,
            entryId,
            namespace,
            isDefault,
            tags != null ? List.copyOf(tags) : List.of()
        );
    }
}
