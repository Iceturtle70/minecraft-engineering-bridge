package net.engineeringbridge.diagnostics;

import net.engineeringbridge.gameplay.Position3D;
import java.util.List;
import java.util.Map;

public record BridgeEventRecord(
    long eventId,
    long timestamp,
    long tick,
    String eventType,
    List<String> affectedIds,
    Position3D pos,
    String threadName,
    Map<String, String> context,
    String correlationId,
    String provenance,
    String verificationStatus
) {
    public static BridgeEventRecord of(
        long eventId,
        long tick,
        String eventType,
        List<String> affectedIds,
        Position3D pos,
        Map<String, String> context,
        String correlationId
    ) {
        return new BridgeEventRecord(
            eventId,
            System.currentTimeMillis(),
            tick,
            eventType,
            affectedIds != null ? List.copyOf(affectedIds) : List.of(),
            pos,
            Thread.currentThread().getName(),
            context != null ? Map.copyOf(context) : Map.of(),
            correlationId,
            "FABRIC_EVENT_BUS",
            "VERIFIED"
        );
    }
}
