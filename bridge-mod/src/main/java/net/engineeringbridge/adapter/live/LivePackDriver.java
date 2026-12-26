package net.engineeringbridge.adapter.live;

import net.engineeringbridge.studio.StudioPayloads;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.LiveErrorRingBuffer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.resource.ResourcePackManager;
import net.minecraft.resource.ResourcePackProfile;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.util.WorldSavePath;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Live Resource-Pack and Data-Pack inspection & async-safe reload driver for Fabric 1.21.1.
 */
public final class LivePackDriver {

    public StudioPayloads.PacksListSummary listPacks() {
        MinecraftClient client = MinecraftClient.getInstance();
        String rpDir = FabricLoader.getInstance().getGameDir().resolve("resourcepacks").toAbsolutePath().toString();
        String dpDir = null;

        List<StudioPayloads.PackEntry> rpEntries = new ArrayList<>();
        List<StudioPayloads.PackEntry> dpEntries = new ArrayList<>();

        if (client != null) {
            try {
                rpDir = client.getResourcePackDir().toAbsolutePath().toString();
                rpEntries = LiveThreadExecutor.runOnClientSync(client, () -> collectManagerEntries(client.getResourcePackManager(), "RESOURCE"), 5);
            } catch (Exception ignored) {}

            IntegratedServer server = client.getServer();
            if (server != null) {
                try {
                    Path saveDp = server.getSavePath(WorldSavePath.DATAPACKS);
                    if (saveDp != null) {
                        dpDir = saveDp.toAbsolutePath().toString();
                    }
                    dpEntries = LiveThreadExecutor.runOnServerSync(server, () -> collectManagerEntries(server.getDataPackManager(), "DATA"), 5);
                } catch (Exception ignored) {}
            }
        }
        return new StudioPayloads.PacksListSummary(rpEntries, dpEntries, rpDir, dpDir);
    }

    public StudioPayloads.PackReloadResult applyResourcePacks(
        List<String> enablePacks,
        List<String> disablePacks,
        boolean reload
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return new StudioPayloads.PackReloadResult(false, "RESOURCE", 0, List.of(), List.of(), List.of(), "MinecraftClient not available");
        }
        LiveErrorRingBuffer errBuf = BridgeRuntimeHooks.getErrorBuffer();
        long beforeErrId = errBuf != null ? errBuf.latestId() : 0L;
        long t0 = System.currentTimeMillis();
        List<String> targetSlugs = normalizePackSlugs(enablePacks);

        try {
            record Prep(List<String> enabled, List<String> unresolved, CompletableFuture<Void> future) {}
            Prep prep = LiveThreadExecutor.runOnClientSync(client, () -> {
                ResourcePackManager rpm = client.getResourcePackManager();
                rpm.scanPacks();
                List<String> unresolved = new ArrayList<>();
                List<String> target = computeNextEnabled(rpm, enablePacks, disablePacks, unresolved);
                rpm.setEnabledProfiles(target);
                client.options.refreshResourcePacks(rpm);
                client.options.write();
                CompletableFuture<Void> fut = reload ? client.reloadResources() : CompletableFuture.completedFuture(null);
                return new Prep(new ArrayList<>(rpm.getEnabledIds()), unresolved, fut);
            }, 10);

            if (prep.future() != null) {
                prep.future().get(35, TimeUnit.SECONDS);
            }
            long ms = Math.max(0L, System.currentTimeMillis() - t0);
            List<String> newErrors = new ArrayList<>();
            List<String> missingTextures = new ArrayList<>();
            List<String> blockingErrors = new ArrayList<>();
            collectPackErrors(errBuf, beforeErrId, targetSlugs, newErrors, missingTextures, blockingErrors);

            boolean ok = prep.unresolved().isEmpty() && blockingErrors.isEmpty();
            String errMsg = buildPackErrorMessage(prep.unresolved(), blockingErrors);

            return new StudioPayloads.PackReloadResult(
                ok,
                "RESOURCE",
                ms,
                prep.enabled(),
                newErrors,
                missingTextures,
                errMsg
            );
        } catch (Exception e) {
            long ms = Math.max(0L, System.currentTimeMillis() - t0);
            return new StudioPayloads.PackReloadResult(false, "RESOURCE", ms, List.of(), List.of(e.getMessage()), List.of(), e.getMessage());
        }
    }

    public StudioPayloads.PackReloadResult reloadDataPacks(
        List<String> enablePacks,
        List<String> disablePacks
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        IntegratedServer server = client != null ? client.getServer() : null;
        if (server == null) {
            return new StudioPayloads.PackReloadResult(false, "DATA", 0, List.of(), List.of(), List.of(), "IntegratedServer not running (join a test world first)");
        }
        LiveErrorRingBuffer errBuf = BridgeRuntimeHooks.getErrorBuffer();
        long beforeErrId = errBuf != null ? errBuf.latestId() : 0L;
        long t0 = System.currentTimeMillis();
        List<String> targetSlugs = normalizePackSlugs(enablePacks);

        try {
            record Prep(List<String> enabled, List<String> unresolved, CompletableFuture<Void> future) {}
            Prep prep = LiveThreadExecutor.runOnServerSync(server, () -> {
                ResourcePackManager dpm = server.getDataPackManager();
                dpm.scanPacks();
                List<String> unresolved = new ArrayList<>();
                List<String> target = computeNextEnabled(dpm, enablePacks, disablePacks, unresolved);
                CompletableFuture<Void> fut = server.reloadResources(target);
                return new Prep(target, unresolved, fut);
            }, 10);

            if (prep.future() != null) {
                prep.future().get(35, TimeUnit.SECONDS);
            }
            long ms = Math.max(0L, System.currentTimeMillis() - t0);
            List<String> newErrors = new ArrayList<>();
            List<String> missingTextures = new ArrayList<>();
            List<String> blockingErrors = new ArrayList<>();
            collectPackErrors(errBuf, beforeErrId, targetSlugs, newErrors, missingTextures, blockingErrors);

            boolean ok = prep.unresolved().isEmpty() && blockingErrors.isEmpty();
            String errMsg = buildPackErrorMessage(prep.unresolved(), blockingErrors);

            return new StudioPayloads.PackReloadResult(
                ok,
                "DATA",
                ms,
                prep.enabled(),
                newErrors,
                missingTextures,
                errMsg
            );
        } catch (Exception e) {
            long ms = Math.max(0L, System.currentTimeMillis() - t0);
            return new StudioPayloads.PackReloadResult(false, "DATA", ms, List.of(), List.of(e.getMessage()), List.of(), e.getMessage());
        }
    }

    private static List<StudioPayloads.PackEntry> collectManagerEntries(ResourcePackManager mgr, String kind) {
        mgr.scanPacks();
        Set<String> enabled = new LinkedHashSet<>(mgr.getEnabledIds());
        List<StudioPayloads.PackEntry> out = new ArrayList<>();
        for (ResourcePackProfile prof : mgr.getProfiles()) {
            String id = prof.getId();
            String disp = prof.getDisplayName() != null ? prof.getDisplayName().getString() : id;
            out.add(new StudioPayloads.PackEntry(id, disp, enabled.contains(id), prof.isRequired(), kind));
        }
        return out;
    }

    private static List<String> computeNextEnabled(
        ResourcePackManager mgr,
        List<String> enablePacks,
        List<String> disablePacks,
        List<String> unresolvedEnable
    ) {
        Collection<ResourcePackProfile> profiles = mgr.getProfiles();
        Set<String> disableResolved = new LinkedHashSet<>();
        if (disablePacks != null) {
            for (String req : disablePacks) {
                String r = resolvePackId(req, profiles);
                if (r != null) disableResolved.add(r);
            }
        }

        List<String> next = new ArrayList<>();
        for (String cur : mgr.getEnabledIds()) {
            if (!disableResolved.contains(cur) || isRequiredPack(cur, profiles)) {
                if (!next.contains(cur)) {
                    next.add(cur);
                }
            }
        }
        if (enablePacks != null) {
            for (String req : enablePacks) {
                if (req == null || req.isBlank()) {
                    continue;
                }
                String resolved = resolvePackId(req, profiles);
                if (resolved == null) {
                    if (unresolvedEnable != null && !unresolvedEnable.contains(req)) {
                        unresolvedEnable.add(req);
                    }
                } else if (!disableResolved.contains(resolved)) {
                    next.remove(resolved);
                    next.add(resolved);
                }
            }
        }
        return next;
    }

    private static boolean isRequiredPack(String id, Collection<ResourcePackProfile> profiles) {
        for (ResourcePackProfile p : profiles) {
            if (p.getId().equals(id)) {
                return p.isRequired();
            }
        }
        return false;
    }

    private static String resolvePackId(String raw, Collection<ResourcePackProfile> profiles) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        for (ResourcePackProfile p : profiles) {
            if (p.getId().equals(trimmed)) {
                return p.getId();
            }
        }
        String withFile = trimmed.startsWith("file/") ? trimmed : "file/" + trimmed;
        for (ResourcePackProfile p : profiles) {
            if (p.getId().equals(withFile) || p.getId().equalsIgnoreCase(withFile) || p.getId().equalsIgnoreCase(trimmed)) {
                return p.getId();
            }
        }
        return null;
    }

    private static List<String> normalizePackSlugs(List<String> enablePacks) {
        List<String> slugs = new ArrayList<>();
        if (enablePacks == null) {
            return slugs;
        }
        for (String raw : enablePacks) {
            if (raw == null) {
                continue;
            }
            String s = raw.trim().toLowerCase(Locale.ROOT);
            if (s.startsWith("file/")) {
                s = s.substring("file/".length());
            }
            if (s.endsWith(".zip")) {
                s = s.substring(0, s.length() - ".zip".length());
            }
            s = s.trim();
            if (!s.isEmpty() && !slugs.contains(s)) {
                slugs.add(s);
            }
        }
        return slugs;
    }

    private static String buildPackErrorMessage(List<String> unresolved, List<String> blockingErrors) {
        List<String> parts = new ArrayList<>();
        if (!unresolved.isEmpty()) {
            parts.add("Requested pack(s) not found: " + String.join(", ", unresolved));
        }
        if (!blockingErrors.isEmpty()) {
            parts.add(String.join(" | ", blockingErrors));
        }
        return parts.isEmpty() ? null : String.join(" | ", parts);
    }

    private static void collectPackErrors(
        LiveErrorRingBuffer errBuf,
        long sinceId,
        List<String> targetSlugs,
        List<String> newErrors,
        List<String> missingTextures,
        List<String> blockingErrors
    ) {
        if (errBuf == null) {
            return;
        }
        for (LiveErrorRingBuffer.CapturedError ce : errBuf.query(sinceId, 60)) {
            String msg = ce.message() != null ? ce.message() : "";
            String formatted = "[" + ce.level() + "/" + ce.logger() + "] " + msg;
            newErrors.add(formatted);
            String lower = msg.toLowerCase(Locale.ROOT);
            if (lower.contains("missing texture") || lower.contains("unable to load model") || lower.contains("couldn't load shader") || lower.contains("failed to load")) {
                missingTextures.add(msg);
            }
            if ("ERROR".equalsIgnoreCase(ce.level())) {
                boolean fatalReload = lower.contains("resource reload failed")
                    || lower.contains("failed to reload data packs")
                    || lower.contains("resource reload recovery");
                boolean matchesTarget = !targetSlugs.isEmpty() && targetSlugs.stream().anyMatch(lower::contains);
                boolean emptyTargetParseError = targetSlugs.isEmpty()
                    && (lower.contains("couldn't parse data file") || lower.contains("parsing error loading"));
                if (fatalReload || matchesTarget || emptyTargetParseError) {
                    blockingErrors.add(formatted);
                }
            }
        }
    }
}
