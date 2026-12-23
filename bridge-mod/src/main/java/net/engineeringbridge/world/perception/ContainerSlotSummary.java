package net.engineeringbridge.world.perception;

import java.util.List;
import java.util.Map;

public record ContainerSlotSummary(
    int slot,
    String itemId,
    int count,
    int maxCount,
    String customName,
    List<String> lore,
    Map<String, String> components
) {
    public static ContainerSlotSummary empty(int slot) {
        return new ContainerSlotSummary(slot, "minecraft:air", 0, 64, null, List.of(), Map.of());
    }
}
