package net.engineeringbridge.inspection;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

public class InspectionController {

    public ItemStackDiffSummary diffItemStacks(ItemStackInspectionSummary a, ItemStackInspectionSummary b, String dimension) {
        if (a == null && b == null) {
            return ItemStackDiffSummary.of(true, 0, 0, List.of(), List.of(), List.of(), Map.of(),
                PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "INSPECTION_DIFF"));
        }
        if (a == null) {
            return ItemStackDiffSummary.of(false, b.count(), 0, List.of("ALL"), List.of(), List.of(), Map.of("created", b.itemId()),
                PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "INSPECTION_DIFF"));
        }
        if (b == null) {
            return ItemStackDiffSummary.of(false, -a.count(), 0, List.of(), List.of("ALL"), List.of(), Map.of("deleted", a.itemId()),
                PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "INSPECTION_DIFF"));
        }

        int countDelta = b.count() - a.count();
        int damageA = a.damage() != null ? a.damage() : 0;
        int damageB = b.damage() != null ? b.damage() : 0;
        int damageDelta = damageB - damageA;

        Map<String, String> compsA = new HashMap<>();
        if (a.components() != null) {
            for (DataComponentSummary c : a.components()) {
                compsA.put(c.componentType(), c.valueString());
            }
        }

        Map<String, String> compsB = new HashMap<>();
        if (b.components() != null) {
            for (DataComponentSummary c : b.components()) {
                compsB.put(c.componentType(), c.valueString());
            }
        }

        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        List<String> modified = new ArrayList<>();
        Map<String, String> details = new HashMap<>();

        for (Map.Entry<String, String> eb : compsB.entrySet()) {
            if (!compsA.containsKey(eb.getKey())) {
                added.add(eb.getKey());
                details.put("added." + eb.getKey(), eb.getValue());
            } else if (!Objects.equals(compsA.get(eb.getKey()), eb.getValue())) {
                modified.add(eb.getKey());
                details.put("modified." + eb.getKey(), compsA.get(eb.getKey()) + " -> " + eb.getValue());
            }
        }

        for (String ka : compsA.keySet()) {
            if (!compsB.containsKey(ka)) {
                removed.add(ka);
                details.put("removed." + ka, compsA.get(ka));
            }
        }

        boolean identical = Objects.equals(a.itemId(), b.itemId())
            && countDelta == 0
            && damageDelta == 0
            && added.isEmpty()
            && removed.isEmpty()
            && modified.isEmpty();

        return ItemStackDiffSummary.of(
            identical,
            countDelta,
            damageDelta,
            added,
            removed,
            modified,
            details,
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "INSPECTION_DIFF")
        );
    }
}
