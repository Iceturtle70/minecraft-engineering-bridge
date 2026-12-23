package net.engineeringbridge.telemetry;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Thread-safe ring buffer for capturing recent bridge logs, warnings, and errors.
 */
public class LogRingBuffer {
    public record LogEntry(long timestampEpochMs, String level, String message) {}

    private final int maxEntries;
    private final ConcurrentLinkedQueue<LogEntry> entries = new ConcurrentLinkedQueue<>();

    public LogRingBuffer(int maxEntries) {
        this.maxEntries = maxEntries;
    }

    public LogRingBuffer() {
        this(100);
    }

    public void log(String level, String message) {
        entries.add(new LogEntry(System.currentTimeMillis(), level, message));
        while (entries.size() > maxEntries) {
            entries.poll();
        }
    }

    public List<LogEntry> getRecentLogs() {
        return new ArrayList<>(entries);
    }

    public void clear() {
        entries.clear();
    }
}
