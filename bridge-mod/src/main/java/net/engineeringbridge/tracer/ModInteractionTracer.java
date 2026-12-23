package net.engineeringbridge.tracer;

import net.engineeringbridge.diagnostics.BridgeEventRecord;
import net.engineeringbridge.diagnostics.EventRingBuffer;
import net.engineeringbridge.world.perception.PerceptionMetadata;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class ModInteractionTracer {
    private final EventRingBuffer eventBuffer;
    private final ConcurrentHashMap<String, ActiveTraceSession> activeTraces = new ConcurrentHashMap<>();

    public record ActiveTraceSession(
        String traceId,
        String actionName,
        long startTimestamp,
        long startTick,
        String heldItem,
        String targetBlock
    ) {}

    public ModInteractionTracer(EventRingBuffer eventBuffer) {
        this.eventBuffer = eventBuffer;
    }

    public ActiveTraceSession beginTrace(String traceId, String actionName, String heldItem, String targetBlock, long currentTick) {
        String id = (traceId != null && !traceId.isBlank()) ? traceId : "trace_" + System.currentTimeMillis();
        ActiveTraceSession session = new ActiveTraceSession(id, actionName, System.currentTimeMillis(), currentTick, heldItem, targetBlock);
        activeTraces.put(id, session);
        return session;
    }

    public ModInteractionReport endTrace(
        String traceId,
        long currentTick,
        List<String> worldChanges,
        List<String> toolTags,
        String dimension
    ) {
        ActiveTraceSession session = activeTraces.remove(traceId);
        long startTick = session != null ? session.startTick() : currentTick;
        long startTime = session != null ? session.startTimestamp() : System.currentTimeMillis();
        double durationMs = (double) (System.currentTimeMillis() - startTime);
        String action = session != null ? session.actionName() : "UNKNOWN";
        String heldItem = session != null ? session.heldItem() : "unknown";
        String targetBlock = session != null ? session.targetBlock() : "unknown";

        List<BridgeEventRecord> events = eventBuffer != null
            ? eventBuffer.query(null, traceId, startTick, 200)
            : List.of();

        Set<String> involvedMods = new HashSet<>();
        if (heldItem != null && heldItem.contains(":")) {
            involvedMods.add(heldItem.split(":")[0]);
        }
        if (targetBlock != null && targetBlock.contains(":")) {
            involvedMods.add(targetBlock.split(":")[0]);
        }
        for (BridgeEventRecord ev : events) {
            for (String aff : ev.affectedIds()) {
                if (aff.contains(":")) {
                    involvedMods.add(aff.split(":")[0]);
                }
            }
        }
        if (worldChanges != null) {
            for (String wc : worldChanges) {
                if (wc.contains(":")) {
                    involvedMods.add(wc.split(":")[0]);
                }
            }
        }

        String hypothesis;
        if (involvedMods.size() > 1) {
            hypothesis = "Observed multi-mod interaction between: " + String.join(", ", involvedMods);
        } else if (!involvedMods.isEmpty()) {
            hypothesis = "Action executed under primary domain: " + involvedMods.iterator().next();
        } else {
            hypothesis = "Standard action execution with no cross-mod overrides observed.";
        }

        return ModInteractionReport.of(
            traceId,
            action,
            startTick,
            currentTick,
            durationMs,
            targetBlock,
            heldItem,
            toolTags != null ? toolTags : List.of(),
            events,
            worldChanges != null ? worldChanges : List.of(),
            new ArrayList<>(involvedMods),
            hypothesis,
            "VERIFIED",
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "MOD_TRACER")
        );
    }
}
