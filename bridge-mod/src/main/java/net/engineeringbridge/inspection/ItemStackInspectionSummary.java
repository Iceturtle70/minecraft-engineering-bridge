package net.engineeringbridge.inspection;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;
import java.util.Map;

public record ItemStackInspectionSummary(
    String itemId,
    int count,
    int maxCount,
    Integer damage,
    Integer maxDamage,
    String customName,
    List<String> lore,
    boolean unbreakable,
    List<DataComponentSummary> components,
    List<Map<String, String>> attributeModifiers,
    Map<String, Integer> enchantments,
    String customData,
    String rarity,
    boolean isFood,
    PerceptionMetadata metadata
) {
    public static ItemStackInspectionSummary empty(PerceptionMetadata meta) {
        return new ItemStackInspectionSummary(
            "minecraft:air",
            0,
            0,
            null,
            null,
            null,
            List.of(),
            false,
            List.of(),
            List.of(),
            Map.of(),
            null,
            "COMMON",
            false,
            meta
        );
    }
}
