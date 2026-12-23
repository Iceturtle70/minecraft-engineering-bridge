package net.engineeringbridge.diagnostics;

import java.util.Map;

public record TickTelemetryRecord(
    long timestamp,
    long clientTick,
    long serverTick,
    double clientTickDurationMs,
    double serverTickMspt,
    double instantaneousTps,
    int activeEntities,
    int activeBlockEntities,
    int scheduledTicks,
    Map<String, Double> activeCooldowns,
    Map<String, Integer> activeEffectsDurationTicks
) {
    public static TickTelemetryRecord of(
        long clientTick,
        long serverTick,
        double clientTickDurationMs,
        double serverTickMspt,
        int activeEntities,
        int activeBlockEntities,
        int scheduledTicks,
        Map<String, Double> activeCooldowns,
        Map<String, Integer> activeEffectsDurationTicks
    ) {
        double tps = serverTickMspt > 0 ? Math.min(20.0, 1000.0 / serverTickMspt) : 20.0;
        return new TickTelemetryRecord(
            System.currentTimeMillis(),
            clientTick,
            serverTick,
            clientTickDurationMs,
            serverTickMspt,
            tps,
            activeEntities,
            activeBlockEntities,
            scheduledTicks,
            activeCooldowns != null ? Map.copyOf(activeCooldowns) : Map.of(),
            activeEffectsDurationTicks != null ? Map.copyOf(activeEffectsDurationTicks) : Map.of()
        );
    }
}
