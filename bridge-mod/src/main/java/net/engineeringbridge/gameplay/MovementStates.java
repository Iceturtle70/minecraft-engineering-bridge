package net.engineeringbridge.gameplay;

public record MovementStates(
    boolean sprinting,
    boolean sneaking,
    boolean jumping,
    boolean fallFlying,
    boolean inWater,
    boolean submerged
) {}
