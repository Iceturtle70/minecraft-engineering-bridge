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
    boolean visible,
    String tooltip,
    int depth
) {
    public GuiWidgetSummary(
        int index,
        String type,
        String text,
        int x,
        int y,
        int width,
        int height,
        boolean active,
        boolean visible
    ) {
        this(index, type, text, x, y, width, height, active, visible, null, 0);
    }
}
