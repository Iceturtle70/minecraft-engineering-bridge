package net.engineeringbridge.diagnostics;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;

public class DiagnosticsController {
    private final EventRingBuffer eventBuffer;
    private final PacketTracingManager packetTracing;
    private final TickInspector tickInspector;

    public DiagnosticsController(EventRingBuffer eventBuffer, PacketTracingManager packetTracing, TickInspector tickInspector) {
        this.eventBuffer = eventBuffer != null ? eventBuffer : new EventRingBuffer();
        this.packetTracing = packetTracing != null ? packetTracing : new PacketTracingManager();
        this.tickInspector = tickInspector != null ? tickInspector : new TickInspector();
    }

    public DiagnosticsController() {
        this(new EventRingBuffer(), new PacketTracingManager(), new TickInspector());
    }

    public EventRingBuffer getEventBuffer() {
        return eventBuffer;
    }

    public PacketTracingManager getPacketTracing() {
        return packetTracing;
    }

    public TickInspector getTickInspector() {
        return tickInspector;
    }

    public DiagnosticsPayloads.EventsQueryResponse queryEvents(DiagnosticsPayloads.EventsQueryRequest request, String dimension) {
        int limit = (request != null && request.limit() != null && request.limit() > 0) ? request.limit() : 100;
        String typeFilter = request != null ? request.typeFilter() : null;
        String corrFilter = request != null ? request.correlationFilter() : null;
        Long sinceTick = request != null ? request.sinceTick() : null;

        List<BridgeEventRecord> matched = eventBuffer.query(typeFilter, corrFilter, sinceTick, limit);
        return new DiagnosticsPayloads.EventsQueryResponse(
            matched.size(),
            matched,
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "EVENT_BUS")
        );
    }

    public DiagnosticsPayloads.PacketTraceResponse queryPackets(String direction, String typeFilter, Integer limit, String dimension) {
        int max = limit != null && limit > 0 ? limit : 100;
        List<PacketTraceRecord> list = packetTracing.query(direction, typeFilter, max);
        return new DiagnosticsPayloads.PacketTraceResponse(
            packetTracing.isEnabled(),
            list.size(),
            list,
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "NETWORK_PIPELINE")
        );
    }

    public DiagnosticsPayloads.PacketTraceConfig setPacketTracingEnabled(boolean enabled, String dimension) {
        packetTracing.setEnabled(enabled);
        return new DiagnosticsPayloads.PacketTraceConfig(
            enabled,
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "NETWORK_CONFIG")
        );
    }

    public DiagnosticsPayloads.TickDiagnosticsResponse getTickDiagnostics(Integer sampleCount, String dimension) {
        int count = sampleCount != null && sampleCount > 0 ? sampleCount : 60;
        List<TickTelemetryRecord> history = tickInspector.getRecentTicks(count);
        TickTelemetryRecord latest = !history.isEmpty() ? history.get(history.size() - 1) : null;
        TickInspector.TickStats stats = tickInspector.getStats(count);

        return new DiagnosticsPayloads.TickDiagnosticsResponse(
            latest,
            stats,
            history,
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "TICK_MONITOR")
        );
    }
}
