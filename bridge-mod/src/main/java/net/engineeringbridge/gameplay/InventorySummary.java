package net.engineeringbridge.gameplay;

import java.util.List;
import java.util.Map;

public record InventorySummary(
    int selectedSlot,
    ItemStackSummary mainHand,
    ItemStackSummary offHand,
    Map<String, ItemStackSummary> armor,
    List<ItemStackSummary> mainInventory,
    List<AccessorySlotSummary> accessories
) {}
