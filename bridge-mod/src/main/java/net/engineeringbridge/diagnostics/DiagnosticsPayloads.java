package net.engineeringbridge.diagnostics;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;

public class DiagnosticsPayloads {

    public record EventsQueryRequest(
        String typeFilter,
        String correlationFilter,
        Long sinceTick,
        Integer limit
    ) {}

    public record EventsQueryResponse(
        int count,
        List<BridgeEventRecord> events,
        PerceptionMetadata metadata
    ) {}

    public record PacketTraceConfig(
        boolean enabled,
        PerceptionMetadata metadata
    ) {}

    public record PacketTraceResponse(
        boolean enabled,
        int count,
        List<PacketTraceRecord> packets,
        PerceptionMetadata metadata
    ) {}

    public record TickDiagnosticsResponse(
        TickTelemetryRecord latest,
        TickInspector.TickStats stats,
        List<TickTelemetryRecord> history,
        PerceptionMetadata metadata
    ) {}
}
