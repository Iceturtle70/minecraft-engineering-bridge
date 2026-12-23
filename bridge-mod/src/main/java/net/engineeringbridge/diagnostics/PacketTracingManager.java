package net.engineeringbridge.diagnostics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class PacketTracingManager {
    private final int capacity;
    private final PacketTraceRecord[] buffer;
    private int head = 0;
    private int size = 0;
    private final AtomicLong traceSequence = new AtomicLong(1);
    private final AtomicBoolean enabled = new AtomicBoolean(false); // default OFF
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    public PacketTracingManager(int capacity) {
        this.capacity = capacity > 0 ? capacity : 1024;
        this.buffer = new PacketTraceRecord[this.capacity];
    }

    public PacketTracingManager() {
        this(1024);
    }

    public boolean isEnabled() {
        return enabled.get();
    }

    public void setEnabled(boolean value) {
        enabled.set(value);
    }

    public long nextTraceId() {
        return traceSequence.getAndIncrement();
    }

    public void recordPacket(String direction, String packetType, int sizeBytes, String payloadSummary, String channel, String correlationId, long tick) {
        if (!enabled.get()) return;
        PacketTraceRecord rec = PacketTraceRecord.of(
            nextTraceId(), tick, direction, packetType, sizeBytes, payloadSummary, channel, correlationId
        );
        rwLock.writeLock().lock();
        try {
            buffer[head] = rec;
            head = (head + 1) % capacity;
            if (size < capacity) {
                size++;
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public List<PacketTraceRecord> query(String direction, String typeFilter, int limit) {
        int max = limit > 0 ? limit : 100;
        rwLock.readLock().lock();
        try {
            List<PacketTraceRecord> matched = new ArrayList<>();
            int count = 0;
            for (int i = 0; i < size && count < max; i++) {
                int idx = (head - 1 - i + capacity) % capacity;
                PacketTraceRecord rec = buffer[idx];
                if (rec == null) continue;

                if (direction != null && !direction.isBlank() && !direction.equalsIgnoreCase(rec.direction())) {
                    continue;
                }
                if (typeFilter != null && !typeFilter.isBlank() && !rec.packetType().toLowerCase().contains(typeFilter.toLowerCase())) {
                    continue;
                }
                matched.add(rec);
                count++;
            }
            Collections.reverse(matched);
            return matched;
        } finally {
            rwLock.readLock().unlock();
        }
    }

    public void clear() {
        rwLock.writeLock().lock();
        try {
            head = 0;
            size = 0;
        } finally {
            rwLock.writeLock().unlock();
        }
    }
}
