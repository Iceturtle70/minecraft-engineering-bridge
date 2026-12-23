package net.engineeringbridge.telemetry;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * High-performance, lock-free ring buffer for recording frametimes in nanoseconds.
 * Thread-safe and zero-allocation on the render thread.
 */
public class FrametimeRingBuffer {
    private static final int DEFAULT_CAPACITY = 10000;
    private final long[] buffer;
    private final int capacity;
    private final AtomicInteger head = new AtomicInteger(0);
    private final AtomicLong totalFrames = new AtomicLong(0);

    public FrametimeRingBuffer() {
        this(DEFAULT_CAPACITY);
    }

    public FrametimeRingBuffer(int capacity) {
        this.capacity = capacity;
        this.buffer = new long[capacity];
    }

    /**
     * Record a frame duration in nanoseconds.
     */
    public void recordFrame(long durationNs) {
        if (durationNs <= 0) return;
        int idx = head.getAndIncrement() % capacity;
        if (idx < 0) idx += capacity;
        buffer[idx] = durationNs;
        totalFrames.incrementAndGet();
    }

    /**
     * Get the last N recorded frametimes in chronological order.
     */
    public synchronized long[] getRecentFrametimes(int limit) {
        long total = totalFrames.get();
        if (total == 0) return new long[0];

        int count = (int) Math.min(limit, Math.min(total, capacity));
        long[] result = new long[count];
        int currentHead = head.get();

        for (int i = 0; i < count; i++) {
            int bufferIdx = (currentHead - count + i) % capacity;
            if (bufferIdx < 0) bufferIdx += capacity;
            result[i] = buffer[bufferIdx];
        }
        return result;
    }

    public long getTotalFramesRecorded() {
        return totalFrames.get();
    }

    public void reset() {
        head.set(0);
        totalFrames.set(0);
    }
}
