package net.engineeringbridge.gameplay;

public record GuiWidgetSummary(
    int index,
    String type,
    String text,
    int x,
    int y,
    int width,
    int height,
    boolean active,
    boolean visible
) {}
