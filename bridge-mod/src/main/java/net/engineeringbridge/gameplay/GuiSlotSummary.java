package net.engineeringbridge.gameplay;

public record GuiSlotSummary(
    int slotId,
    int x,
    int y,
    ItemStackSummary item
) {}
