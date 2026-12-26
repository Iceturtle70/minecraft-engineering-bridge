package net.engineeringbridge.gameplay;

import java.util.Collections;
import java.util.List;

public record GuiStateSummary(
    boolean hasActiveScreen,
    String screenClass,
    String screenTitle,
    int slotCount,
    List<GuiSlotSummary> slots,
    List<GuiWidgetSummary> widgets,
    int screenWidth,
    int screenHeight,
    Integer guiLeft,
    Integer guiTop,
    Integer backgroundWidth,
    Integer backgroundHeight,
    String screenType
) {
    public GuiStateSummary(
        boolean hasActiveScreen,
        String screenClass,
        String screenTitle,
        int slotCount,
        List<GuiSlotSummary> slots,
        List<GuiWidgetSummary> widgets
    ) {
        this(hasActiveScreen, screenClass, screenTitle, slotCount, slots, widgets, 0, 0, null, null, null, null, screenClass);
    }

    public GuiStateSummary(
        boolean hasActiveScreen,
        String screenClass,
        String screenTitle,
        int slotCount,
        List<GuiSlotSummary> slots,
        List<GuiWidgetSummary> widgets,
        int screenWidth,
        int screenHeight,
        Integer guiLeft,
        Integer guiTop,
        Integer backgroundWidth,
        Integer backgroundHeight
    ) {
        this(
            hasActiveScreen,
            screenClass,
            screenTitle,
            slotCount,
            slots,
            widgets,
            screenWidth,
            screenHeight,
            guiLeft,
            guiTop,
            backgroundWidth,
            backgroundHeight,
            screenClass
        );
    }

    public static GuiStateSummary none() {
        return new GuiStateSummary(
            false, null, null, 0, Collections.emptyList(), Collections.emptyList(),
            0, 0, null, null, null, null, null
        );
    }
}
