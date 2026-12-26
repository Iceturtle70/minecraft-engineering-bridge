package net.engineeringbridge.telemetry;

import net.engineeringbridge.diagnostics.PacketTracingManager;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Pure-JDK runtime hook coordinator bridging Mixins/Log4j2 appenders to telemetry ring buffers.
 */
public final class BridgeRuntimeHooks {
    private static volatile FrametimeRingBuffer frametimeBuffer = new FrametimeRingBuffer();
    private static volatile PacketTracingManager packetTracing;
    private static volatile LiveErrorRingBuffer errorBuffer = new LiveErrorRingBuffer();
    private static final AtomicLong latestWorldTick = new AtomicLong(0);

    private BridgeRuntimeHooks() {}

    public static void bind(
        FrametimeRingBuffer frametimes,
        PacketTracingManager packets,
        LiveErrorRingBuffer errors
    ) {
        if (frametimes != null) {
            frametimeBuffer = frametimes;
        }
        if (packets != null) {
            packetTracing = packets;
        }
        if (errors != null) {
            errorBuffer = errors;
        }
    }

    public static void recordFrameNs(long durationNs) {
        FrametimeRingBuffer buf = frametimeBuffer;
        if (buf != null && durationNs > 0) {
            buf.recordFrame(durationNs);
        }
    }

    public static boolean isPacketTracingEnabled() {
        PacketTracingManager mgr = packetTracing;
        return mgr != null && mgr.isEnabled();
    }

    public static void recordPacket(
        String direction,
        String packetType,
        int sizeBytes,
        String summary,
        String channel
    ) {
        PacketTracingManager mgr = packetTracing;
        if (mgr != null && mgr.isEnabled()) {
            mgr.recordPacket(direction, packetType, sizeBytes, summary, channel, null, latestWorldTick.get());
        }
    }

    public static void recordError(
        String level,
        String logger,
        String exceptionClass,
        String message,
        List<String> topFrames
    ) {
        LiveErrorRingBuffer buf = errorBuffer;
        if (buf != null) {
            buf.recordError(level, logger, exceptionClass, message, topFrames);
        }
    }

    public static void updateTick(long tick) {
        latestWorldTick.set(tick);
    }

    public static long getLatestTick() {
        return latestWorldTick.get();
    }

    public static LiveErrorRingBuffer getErrorBuffer() {
        return errorBuffer;
    }

    public static FrametimeRingBuffer getFrametimeBuffer() {
        return frametimeBuffer;
    }

    public static PacketTracingManager getPacketTracing() {
        return packetTracing;
    }
}
