package net.engineeringbridge.world;

public record WorldSummary(
    String name,
    String displayName,
    long lastPlayedEpochMs,
    String version,
    boolean requiresConversion
) {}
