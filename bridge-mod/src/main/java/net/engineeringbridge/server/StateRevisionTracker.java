package net.engineeringbridge.server;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tracks monotonic per-domain state revisions and content digests for token-minimal delta polling.
 */
public final class StateRevisionTracker {
    private static final int MAX_HISTORY = 16;

    public record SnapshotEntry(long rev, String digest, Map<String, Object> parsedSnapshot) {}

    private static final class DomainState {
        final AtomicLong currentRev = new AtomicLong(0);
        volatile String lastDigest = "";
        final Map<Long, SnapshotEntry> history = new LinkedHashMap<>(16, 0.75f, false) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, SnapshotEntry> eldest) {
                return size() > MAX_HISTORY;
            }
        };
    }

    private final Map<String, DomainState> domains = new ConcurrentHashMap<>();

    public synchronized long record(String domain, String canonicalPayloadJson, Map<String, Object> parsedSnapshot) {
        DomainState ds = domains.computeIfAbsent(domain, k -> new DomainState());
        String digest = sha256(canonicalPayloadJson != null ? canonicalPayloadJson : "");
        if (digest.equals(ds.lastDigest) && ds.currentRev.get() > 0) {
            return ds.currentRev.get();
        }
        long nextRev = ds.currentRev.incrementAndGet();
        ds.lastDigest = digest;
        ds.history.put(nextRev, new SnapshotEntry(nextRev, digest, parsedSnapshot));
        return nextRev;
    }

    public synchronized long currentRev(String domain) {
        DomainState ds = domains.get(domain);
        return ds != null ? ds.currentRev.get() : 0L;
    }

    public synchronized SnapshotEntry getEntry(String domain, long rev) {
        DomainState ds = domains.get(domain);
        return ds != null ? ds.history.get(rev) : null;
    }

    private static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] bytes = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(bytes.length * 2);
            for (byte b : bytes) {
                sb.append(Character.forDigit((b >>> 4) & 0xF, 16));
                sb.append(Character.forDigit(b & 0xF, 16));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
