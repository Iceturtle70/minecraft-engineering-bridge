package net.engineeringbridge.diagnostics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class TickInspector {
    private final int capacity;
    private final TickTelemetryRecord[] buffer;
    private int head = 0;
    private int size = 0;
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    public TickInspector(int capacity) {
        this.capacity = capacity > 0 ? capacity : 600; // 30 seconds at 20 tps
        this.buffer = new TickTelemetryRecord[this.capacity];
    }

    public TickInspector() {
        this(600);
    }

    public void recordTick(TickTelemetryRecord record) {
        if (record == null) return;
        rwLock.writeLock().lock();
        try {
            buffer[head] = record;
            head = (head + 1) % capacity;
            if (size < capacity) {
                size++;
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public List<TickTelemetryRecord> getRecentTicks(int count) {
        int limit = Math.min(count > 0 ? count : 60, size);
        rwLock.readLock().lock();
        try {
            List<TickTelemetryRecord> list = new ArrayList<>(limit);
            for (int i = 0; i < limit; i++) {
                int idx = (head - 1 - i + capacity) % capacity;
                if (buffer[idx] != null) {
                    list.add(buffer[idx]);
                }
            }
            Collections.reverse(list);
            return list;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public TickStats getStats(int sampleCount) {
        List<TickTelemetryRecord> samples = getRecentTicks(sampleCount);
        if (samples.isEmpty()) {
            return new TickStats(0.0, 0.0, 0.0, 0.0, 20.0, 0.0, 0);
        }

        double sumMspt = 0.0;
        double minMspt = Double.MAX_VALUE;
        double maxMspt = 0.0;
        double sumClientMs = 0.0;
        List<Double> msptList = new ArrayList<>(samples.size());

        for (TickTelemetryRecord r : samples) {
            double m = r.serverTickMspt();
            sumMspt += m;
            minMspt = Math.min(minMspt, m);
            maxMspt = Math.max(maxMspt, m);
            sumClientMs += r.clientTickDurationMs();
            msptList.add(m);
        }

        Collections.sort(msptList);
        int p95Idx = (int) Math.ceil(msptList.size() * 0.95) - 1;
        double p95Mspt = msptList.get(Math.max(0, p95Idx));
        double meanMspt = sumMspt / samples.size();
        double meanClientMs = sumClientMs / samples.size();
        double currentTps = meanMspt > 0 ? Math.min(20.0, 1000.0 / meanMspt) : 20.0;

        return new TickStats(
            meanMspt,
            minMspt != Double.MAX_VALUE ? minMspt : 0.0,
            maxMspt,
            p95Mspt,
            currentTps,
            meanClientMs,
            samples.size()
        );
    }

    public record TickStats(
        double meanServerMspt,
        double minServerMspt,
        double maxServerMspt,
        double p95ServerMspt,
        double estimatedTps,
        double meanClientDurationMs,
        int sampleCount
    ) {}
}
