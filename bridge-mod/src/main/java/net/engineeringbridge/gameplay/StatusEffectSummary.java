package net.engineeringbridge.gameplay;

public record StatusEffectSummary(
    String id,
    int amplifier,
    int durationTicks,
    double durationSeconds
) {}
