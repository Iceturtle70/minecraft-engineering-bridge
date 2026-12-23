package net.engineeringbridge.gameplay;

public record AccessorySlotSummary(
    String provider,
    String slotName,
    int index,
    ItemStackSummary item
) {}
