package net.engineeringbridge.telemetry;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Thread-safe ring buffer for capturing in-game chat messages, system announcements, and mod feedback.
 */
public class ChatRingBuffer {
    public record ChatEntry(long timestampEpochMs, String type, String sender, String content) {}

    private final int maxEntries;
    private final ConcurrentLinkedQueue<ChatEntry> entries = new ConcurrentLinkedQueue<>();

    public ChatRingBuffer(int maxEntries) {
        this.maxEntries = maxEntries;
    }

    public ChatRingBuffer() {
        this(200);
    }

    public void addMessage(String type, String sender, String content) {
        if (content == null || content.isBlank()) return;
        entries.add(new ChatEntry(System.currentTimeMillis(), type != null ? type : "GAME", sender, content));
        while (entries.size() > maxEntries) {
            entries.poll();
        }
    }

    public List<ChatEntry> getRecentMessages(int limit, String filterQuery) {
        List<ChatEntry> all = new ArrayList<>(entries);
        if (filterQuery != null && !filterQuery.isBlank()) {
            String lower = filterQuery.toLowerCase();
            all.removeIf(e -> !e.content().toLowerCase().contains(lower));
        }
        if (limit > 0 && all.size() > limit) {
            return all.subList(all.size() - limit, all.size());
        }
        return all;
    }

    public void clear() {
        entries.clear();
    }
}
