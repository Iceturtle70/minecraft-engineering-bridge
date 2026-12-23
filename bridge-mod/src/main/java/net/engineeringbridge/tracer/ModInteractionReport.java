package net.engineeringbridge.tracer;

import net.engineeringbridge.diagnostics.BridgeEventRecord;
import net.engineeringbridge.world.perception.PerceptionMetadata;
import java.util.List;

public record ModInteractionReport(
    String traceId,
    String actionName,
    long startedTick,
    long endedTick,
    double durationMs,
    String targetBlock,
    String heldItem,
    List<String> toolTags,
    List<BridgeEventRecord> capturedEvents,
    List<String> worldChanges,
    List<String> involvedMods,
    String hypothesis,
    String verificationStatus,
    PerceptionMetadata metadata
) {
    public static ModInteractionReport of(
        String traceId,
        String actionName,
        long startedTick,
        long endedTick,
        double durationMs,
        String targetBlock,
        String heldItem,
        List<String> toolTags,
        List<BridgeEventRecord> capturedEvents,
        List<String> worldChanges,
        List<String> involvedMods,
        String hypothesis,
        String verificationStatus,
        PerceptionMetadata metadata
    ) {
        return new ModInteractionReport(
            traceId,
            actionName,
            startedTick,
            endedTick,
            durationMs,
            targetBlock,
            heldItem,
            toolTags != null ? List.copyOf(toolTags) : List.of(),
            capturedEvents != null ? List.copyOf(capturedEvents) : List.of(),
            worldChanges != null ? List.copyOf(worldChanges) : List.of(),
            involvedMods != null ? List.copyOf(involvedMods) : List.of(),
            hypothesis != null ? hypothesis : "",
            verificationStatus != null ? verificationStatus : "VERIFIED",
            metadata
        );
    }
}
