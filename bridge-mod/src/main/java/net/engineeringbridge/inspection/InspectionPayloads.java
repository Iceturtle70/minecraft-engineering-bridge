package net.engineeringbridge.inspection;

public class InspectionPayloads {

    public record ItemInspectRequest(
        String targetSlot, // "MAIN_HAND", "OFF_HAND", or slot index string "0"-"45"
        Integer containerSlot,
        Integer containerX,
        Integer containerY,
        Integer containerZ
    ) {}

    public record ItemDiffRequest(
        String baseSlot,
        String targetSlot,
        ItemStackInspectionSummary baseItem,
        ItemStackInspectionSummary targetItem
    ) {}

    public record RegistryQueryRequest(
        String registryId,
        String namespaceFilter,
        String searchFilter,
        Integer offset,
        Integer limit
    ) {}

    public record TagQueryRequest(
        String registryId,
        String tagId
    ) {}
}
