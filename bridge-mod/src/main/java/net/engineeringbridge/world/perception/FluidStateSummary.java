package net.engineeringbridge.world.perception;

public record FluidStateSummary(
    String fluidId,
    int level,
    boolean isStill,
    boolean empty
) {
    public static FluidStateSummary ofEmpty() {
        return new FluidStateSummary("minecraft:empty", 0, false, true);
    }
}
