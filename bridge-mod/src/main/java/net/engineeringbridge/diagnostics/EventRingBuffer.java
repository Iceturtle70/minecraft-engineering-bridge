package net.engineeringbridge.diagnostics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class EventRingBuffer {
    private final int capacity;
    private final BridgeEventRecord[] buffer;
    private int head = 0;
    private int size = 0;
    private final AtomicLong eventSequence = new AtomicLong(1);
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    public EventRingBuffer(int capacity) {
        this.capacity = capacity > 0 ? capacity : 1024;
        this.buffer = new BridgeEventRecord[this.capacity];
    }

    public EventRingBuffer() {
        this(1024);
    }

    public long nextEventId() {
        return eventSequence.getAndIncrement();
    }

    public void add(BridgeEventRecord event) {
        if (event == null) return;
        rwLock.writeLock().lock();
        try {
            buffer[head] = event;
            head = (head + 1) % capacity;
            if (size < capacity) {
                size++;
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public List<BridgeEventRecord> query(String typeFilter, String correlationFilter, Long sinceTick, int limit) {
        int max = limit > 0 ? limit : 100;
        rwLock.readLock().lock();
        try {
            List<BridgeEventRecord> matched = new ArrayList<>();
            int count = 0;
            // Iterate from newest to oldest
            for (int i = 0; i < size && count < max; i++) {
                int idx = (head - 1 - i + capacity) % capacity;
                BridgeEventRecord rec = buffer[idx];
                if (rec == null) continue;

                if (sinceTick != null && rec.tick() < sinceTick) {
                    continue;
                }
                if (typeFilter != null && !typeFilter.isBlank() && !typeFilter.equalsIgnoreCase(rec.eventType())) {
                    continue;
                }
                if (correlationFilter != null && !correlationFilter.isBlank() && !correlationFilter.equals(rec.correlationId())) {
                    continue;
                }
                matched.add(rec);
                count++;
            }
            Collections.reverse(matched); // chronological order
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

    public int size() {
        rwLock.readLock().lock();
        try {
            return size;
        } finally {
            rwLock.readLock().unlock();
        }
    }
}
