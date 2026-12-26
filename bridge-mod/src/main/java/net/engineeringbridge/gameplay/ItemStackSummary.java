package net.engineeringbridge.gameplay;

import java.util.Collections;
import java.util.List;
import java.util.Map;

public record ItemStackSummary(
    String itemId,
    int count,
    String customName,
    List<String> lore,
    boolean glint,
    Map<String, Integer> enchantments,
    String componentsSnbt
) {
    public ItemStackSummary(
        String itemId,
        int count,
        String customName,
        List<String> lore,
        boolean glint,
        Map<String, Integer> enchantments
    ) {
        this(itemId, count, customName, lore, glint, enchantments, null);
    }

    public static ItemStackSummary empty() {
        return new ItemStackSummary("minecraft:air", 0, null, Collections.emptyList(), false, Collections.emptyMap(), null);
    }

    public boolean isEmpty() {
        return itemId == null || "minecraft:air".equalsIgnoreCase(itemId) || count <= 0;
    }
}
