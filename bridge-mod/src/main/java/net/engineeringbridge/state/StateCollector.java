package net.engineeringbridge.state;

import net.engineeringbridge.adapter.MinecraftAdapterFactory;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.util.List;

public class StateCollector {

    public static boolean isMinecraftAvailable() {
        return MinecraftAdapterFactory.getAdapter().isLive();
    }

    public static String getMinecraftVersion() {
        return MinecraftAdapterFactory.getAdapter().getMinecraftVersion();
    }

    public static String getFabricLoaderVersion() {
        try {
            Class<?> fl = Class.forName("net.fabricmc.loader.api.FabricLoader");
            Object inst = fl.getMethod("getInstance").invoke(null);
            Object mod = fl.getMethod("getModContainer", String.class).invoke(inst, "fabricloader");
            if (mod instanceof java.util.Optional<?> opt && opt.isPresent()) {
                Object meta = opt.get().getClass().getMethod("getMetadata").invoke(opt.get());
                Object ver = meta.getClass().getMethod("getVersion").invoke(meta);
                return (String) ver.getClass().getMethod("getFriendlyString").invoke(ver);
            }
        } catch (Exception ignored) {}
        return "0.19.5";
    }

    public static JvmState collectJvmState() {
        MemoryMXBean memBean = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = memBean.getHeapMemoryUsage();

        long gcCount = 0;
        long gcTimeMs = 0;
        List<GarbageCollectorMXBean> gcBeans = ManagementFactory.getGarbageCollectorMXBeans();
        for (GarbageCollectorMXBean gc : gcBeans) {
            long count = gc.getCollectionCount();
            if (count > 0) gcCount += count;
            long time = gc.getCollectionTime();
            if (time > 0) gcTimeMs += time;
        }

        return new JvmState(
            System.getProperty("java.version", "21.0.12"),
            System.getProperty("java.vendor", "Unknown"),
            (int) (heap.getUsed() / (1024 * 1024)),
            (int) (heap.getCommitted() / (1024 * 1024)),
            (int) (heap.getMax() / (1024 * 1024)),
            gcCount,
            gcTimeMs
        );
    }

    public record JvmState(
        String javaVersion,
        String vendor,
        int heapUsedMb,
        int heapTotalMb,
        int heapMaxMb,
        long gcCount,
        long gcTimeMs
    ) {}
}
