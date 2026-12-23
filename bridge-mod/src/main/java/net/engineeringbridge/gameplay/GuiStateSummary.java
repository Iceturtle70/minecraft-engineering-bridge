package net.engineeringbridge.gameplay;

import java.util.Collections;
import java.util.List;

public record GuiStateSummary(
    boolean hasActiveScreen,
    String screenClass,
    String screenTitle,
    int slotCount,
    List<GuiSlotSummary> slots,
    List<GuiWidgetSummary> widgets
) {
    public static GuiStateSummary none() {
        return new GuiStateSummary(false, null, null, 0, Collections.emptyList(), Collections.emptyList());
    }
}
