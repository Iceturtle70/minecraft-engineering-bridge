package net.engineeringbridge.snapshot;

import net.engineeringbridge.world.perception.PerceptionMetadata;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantReadWriteLock;

public class TemporalSnapshotManager {
    private final int capacity;
    private final TemporalStateSnapshot[] buffer;
    private int head = 0;
    private int size = 0;
    private final ReentrantReadWriteLock rwLock = new ReentrantReadWriteLock();

    public TemporalSnapshotManager(int capacity) {
        this.capacity = capacity > 0 ? capacity : 200; // 10 seconds of full state
        this.buffer = new TemporalStateSnapshot[this.capacity];
    }

    public TemporalSnapshotManager() {
        this(200);
    }

    public void record(TemporalStateSnapshot snapshot) {
        if (snapshot == null) return;
        rwLock.writeLock().lock();
        try {
            buffer[head] = snapshot;
            head = (head + 1) % capacity;
            if (size < capacity) {
                size++;
            }
        } finally {
            rwLock.writeLock().unlock();
        }
    }

    public TemporalHistoryResponse getTimeline(Long sinceTick, Integer limit, String dimension) {
        int max = (limit != null && limit > 0) ? limit : 60;
        rwLock.readLock().lock();
        try {
            List<TemporalStateSnapshot> matched = new ArrayList<>();
            for (int i = 0; i < size && matched.size() < max; i++) {
                int idx = (head - 1 - i + capacity) % capacity;
                TemporalStateSnapshot s = buffer[idx];
                if (s == null) continue;
                if (sinceTick != null && s.tick() < sinceTick) {
                    continue;
                }
                matched.add(s);
            }
            Collections.reverse(matched); // chronological order

            long startTick = !matched.isEmpty() ? matched.get(0).tick() : 0;
            long endTick = !matched.isEmpty() ? matched.get(matched.size() - 1).tick() : 0;

            List<Map<String, String>> deltas = new ArrayList<>();
            for (int i = 1; i < matched.size(); i++) {
                TemporalStateSnapshot prev = matched.get(i - 1);
                TemporalStateSnapshot curr = matched.get(i);
                Map<String, String> delta = new HashMap<>();
                delta.put("fromTick", String.valueOf(prev.tick()));
                delta.put("toTick", String.valueOf(curr.tick()));

                if (prev.player() != null && curr.player() != null) {
                    double dx = curr.player().position().x() - prev.player().position().x();
                    double dy = curr.player().position().y() - prev.player().position().y();
                    double dz = curr.player().position().z() - prev.player().position().z();
                    if (Math.abs(dx) > 0.001 || Math.abs(dy) > 0.001 || Math.abs(dz) > 0.001) {
                        delta.put("playerMovement", String.format("%.2f, %.2f, %.2f", dx, dy, dz));
                    }
                }
                if (prev.inventory().size() != curr.inventory().size()) {
                    delta.put("inventoryCountChanged", prev.inventory().size() + " -> " + curr.inventory().size());
                }
                if (!deltas.isEmpty() || !delta.isEmpty()) {
                    deltas.add(delta);
                }
            }

            return TemporalHistoryResponse.of(
                "timeline_" + startTick + "_" + endTick,
                startTick,
                endTick,
                matched,
                deltas,
                PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "TEMPORAL_HISTORY")
            );
        } finally {
            rwLock.readLock().unlock();
        }
    }
}
