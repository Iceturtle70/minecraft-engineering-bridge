package net.engineeringbridge.world.perception;

public record FluidTankSummary(
    int tankIndex,
    String fluidId,
    long amount,
    long capacity
) {}
