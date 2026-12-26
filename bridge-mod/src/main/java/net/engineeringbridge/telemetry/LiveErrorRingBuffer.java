package net.engineeringbridge.telemetry;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Deduplicating thread-safe ring buffer capturing runtime errors and warnings for piggyback reporting.
 */
public final class LiveErrorRingBuffer {
    public record CapturedError(
        long id,
        long timestampMs,
        String level,
        String logger,
        String exceptionClass,
        String message,
        List<String> topFrames,
        int count
    ) {}

    private static final int DEFAULT_CAPACITY = 256;

    private final int capacity;
    private final Deque<CapturedError> entries = new ArrayDeque<>();
    private final AtomicLong seq = new AtomicLong(0);
    private final AtomicLong lastAutoReportedId = new AtomicLong(0);

    public LiveErrorRingBuffer() {
        this(DEFAULT_CAPACITY);
    }

    public LiveErrorRingBuffer(int capacity) {
        this.capacity = capacity > 0 ? capacity : DEFAULT_CAPACITY;
    }

    /**
     * Record a runtime error, deduplicating consecutive or matching exception signatures.
     */
    public synchronized CapturedError recordError(
        String level,
        String logger,
        String exceptionClass,
        String message,
        List<String> topFrames
    ) {
        long now = System.currentTimeMillis();
        String normLevel = (level != null && !level.isBlank()) ? level : "ERROR";
        String normLogger = logger != null ? logger : "";
        String normExc = exceptionClass != null ? exceptionClass : "";
        String normMsg = truncate(message != null ? message : "", 400);
        List<String> frames = topFrames != null ? List.copyOf(topFrames) : Collections.emptyList();
        String sig = signature(normExc, frames, normMsg);

        CapturedError matched = null;
        for (CapturedError existing : entries) {
            if (sig.equals(signature(existing.exceptionClass(), existing.topFrames(), existing.message()))) {
                matched = existing;
                break;
            }
        }

        long newId = seq.incrementAndGet();
        if (matched != null) {
            entries.remove(matched);
            CapturedError updated = new CapturedError(
                newId,
                now,
                normLevel,
                normLogger,
                normExc,
                normMsg,
                frames.isEmpty() ? matched.topFrames() : frames,
                matched.count() + 1
            );
            entries.addLast(updated);
            return updated;
        }

        if (entries.size() >= capacity) {
            entries.removeFirst();
        }
        CapturedError created = new CapturedError(newId, now, normLevel, normLogger, normExc, normMsg, frames, 1);
        entries.addLast(created);
        return created;
    }

    public synchronized List<CapturedError> query(long sinceId, int limit) {
        int max = limit > 0 ? Math.min(limit, capacity) : 50;
        List<CapturedError> result = new ArrayList<>();
        for (CapturedError entry : entries) {
            if (entry.id() > sinceId) {
                result.add(entry);
            }
        }
        if (result.size() > max) {
            return new ArrayList<>(result.subList(result.size() - max, result.size()));
        }
        return result;
    }

    /**
     * Return errors newer than the last piggyback watermark and advance it without clearing {@link #query}.
     */
    public List<CapturedError> drainUnreadForPiggyback(int maxItems) {
        long cursor = lastAutoReportedId.get();
        List<CapturedError> unread = query(cursor, maxItems > 0 ? maxItems : 5);
        if (!unread.isEmpty()) {
            long newest = unread.get(unread.size() - 1).id();
            lastAutoReportedId.accumulateAndGet(newest, Math::max);
        }
        return unread;
    }

    public long latestId() {
        return seq.get();
    }

    public synchronized void clear() {
        entries.clear();
        lastAutoReportedId.set(seq.get());
    }

    private static String signature(String exc, List<String> frames, String msg) {
        String frame0 = (frames != null && !frames.isEmpty()) ? frames.get(0) : "";
        return exc + "|" + frame0 + "|" + truncate(msg, 120);
    }

    private static String truncate(String s, int maxLen) {
        if (s == null) return "";
        if (s.length() <= maxLen) return s;
        return s.substring(0, maxLen) + "...";
    }
}
