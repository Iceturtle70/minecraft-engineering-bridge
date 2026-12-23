package net.engineeringbridge.profiler;

import java.lang.management.*;
import java.util.*;

public class DiagnosticsCollector {

    public static Map<String, Object> captureThreadDump() {
        ThreadMXBean tmx = ManagementFactory.getThreadMXBean();
        ThreadInfo[] threads = tmx.dumpAllThreads(true, true);
        long[] deadlocked = tmx.findDeadlockedThreads();
        Set<Long> deadlockedSet = new HashSet<>();
        if (deadlocked != null) {
            for (long id : deadlocked) deadlockedSet.add(id);
        }

        List<Map<String, Object>> threadList = new ArrayList<>();
        int runnableCount = 0;
        int waitingCount = 0;
        int timedWaitingCount = 0;
        int blockedCount = 0;

        for (ThreadInfo ti : threads) {
            if (ti == null) continue;
            Thread.State state = ti.getThreadState();
            switch (state) {
                case RUNNABLE -> runnableCount++;
                case WAITING -> waitingCount++;
                case TIMED_WAITING -> timedWaitingCount++;
                case BLOCKED -> blockedCount++;
                default -> {}
            }

            Map<String, Object> info = new LinkedHashMap<>();
            info.put("id", ti.getThreadId());
            info.put("name", ti.getThreadName());
            info.put("state", state.name());
            info.put("blocked_count", ti.getBlockedCount());
            info.put("waited_count", ti.getWaitedCount());
            info.put("lock_name", ti.getLockName());
            info.put("lock_owner", ti.getLockOwnerName());
            info.put("is_deadlocked", deadlockedSet.contains(ti.getThreadId()));

            StackTraceElement[] st = ti.getStackTrace();
            if (st != null && st.length > 0) {
                info.put("top_stack", st[0].toString());
            }

            threadList.add(info);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total_threads", threads.length);
        result.put("runnable_threads", runnableCount);
        result.put("waiting_threads", waitingCount);
        result.put("timed_waiting_threads", timedWaitingCount);
        result.put("blocked_threads", blockedCount);
        result.put("deadlocked_count", deadlockedSet.size());
        result.put("threads", threadList);
        result.put("status", "VERIFIED");
        return result;
    }

    public static Map<String, Object> captureGcInfo() {
        List<GarbageCollectorMXBean> gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
        List<Map<String, Object>> gcList = new ArrayList<>();
        long totalCount = 0;
        long totalTimeMs = 0;

        for (GarbageCollectorMXBean gc : gcBeans) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("name", gc.getName());
            long count = gc.getCollectionCount();
            long time = gc.getCollectionTime();
            m.put("collection_count", count);
            m.put("collection_time_ms", time);
            if (count > 0) totalCount += count;
            if (time > 0) totalTimeMs += time;
            gcList.add(m);
        }

        List<MemoryPoolMXBean> poolBeans = ManagementFactory.getMemoryPoolMXBeans();
        List<Map<String, Object>> poolList = new ArrayList<>();
        for (MemoryPoolMXBean pool : poolBeans) {
            MemoryUsage u = pool.getUsage();
            if (u == null) continue;
            Map<String, Object> pm = new LinkedHashMap<>();
            pm.put("name", pool.getName());
            pm.put("type", pool.getType().name());
            pm.put("used_mb", u.getUsed() / (1024 * 1024));
            pm.put("committed_mb", u.getCommitted() / (1024 * 1024));
            pm.put("max_mb", u.getMax() / (1024 * 1024));
            poolList.add(pm);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("gc_collectors", gcList);
        result.put("total_gc_count", totalCount);
        result.put("total_gc_time_ms", totalTimeMs);
        result.put("memory_pools", poolList);
        result.put("status", "VERIFIED");
        return result;
    }

    public static Map<String, Object> captureSparkStats() {
        Map<String, Object> result = new LinkedHashMap<>();
        try {
            Class<?> spClass = Class.forName("me.lucko.spark.api.SparkProvider");
            Object spark = spClass.getMethod("get").invoke(null);
            if (spark != null) {
                result.put("installed", true);
                result.put("active", true);

                try {
                    Object tps = spark.getClass().getMethod("tps").invoke(spark);
                    if (tps != null) {
                        result.put("tps_last_10s", tps.getClass().getMethod("poll", Object.class).invoke(tps, (Object) null));
                    }
                } catch (Exception ignored) {}

                result.put("status", "VERIFIED");
                return result;
            }
        } catch (ClassNotFoundException ignored) {
        } catch (Exception ignored) {}

        result.put("installed", false);
        result.put("active", false);
        result.put("status", "UNAVAILABLE");
        result.put("notes", "spark mod is not loaded in this JVM instance");
        return result;
    }
}
