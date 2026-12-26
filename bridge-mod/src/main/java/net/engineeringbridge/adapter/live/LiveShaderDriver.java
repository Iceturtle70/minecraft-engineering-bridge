package net.engineeringbridge.adapter.live;

import net.engineeringbridge.studio.GlslErrorParser;
import net.engineeringbridge.studio.StudioPayloads;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.LiveErrorRingBuffer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;

/**
 * Reflection-safe live Iris 1.8.x shader inspection, option override queuing, reload, and error diagnostics driver.
 */
public final class LiveShaderDriver {
    private static final String IRIS_CLASS = "net.irisshaders.iris.Iris";

    public StudioPayloads.ShaderStatusSummary getShaderStatus() {
        boolean irisInstalled = FabricLoader.getInstance().isModLoaded("iris");
        List<String> available = scanAvailablePacks();
        if (!irisInstalled) {
            return new StudioPayloads.ShaderStatusSummary(
                false, false, null, null, false, false, null, Map.of(), available, null, List.of()
            );
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return readStatusUnlocked(available);
        }
        try {
            return LiveThreadExecutor.runOnClientSync(client, () -> readStatusUnlocked(available), 5);
        } catch (Exception e) {
            return new StudioPayloads.ShaderStatusSummary(
                true, false, null, null, false, false, null, Map.of(), available,
                "Status query failed: " + e.getMessage(), List.of()
            );
        }
    }

    @SuppressWarnings("unchecked")
    private StudioPayloads.ShaderStatusSummary readStatusUnlocked(List<String> available) {
        try {
            Class<?> irisCls = Class.forName(IRIS_CLASS);
            Object cfg = irisCls.getMethod("getIrisConfig").invoke(null);
            boolean enabled = (boolean) cfg.getClass().getMethod("areShadersEnabled").invoke(cfg);
            String currentPack = null;
            Object packNameObj = irisCls.getMethod("getCurrentPackName").invoke(null);
            if (packNameObj != null && !packNameObj.toString().isBlank()) {
                currentPack = packNameObj.toString();
            } else {
                Optional<?> optName = (Optional<?>) cfg.getClass().getMethod("getShaderPackName").invoke(cfg);
                if (optName != null && optName.isPresent()) {
                    currentPack = String.valueOf(optName.get());
                }
            }

            Object pipeMgr = irisCls.getMethod("getPipelineManager").invoke(null);
            Object pipeline = pipeMgr != null ? pipeMgr.getClass().getMethod("getPipelineNullable").invoke(pipeMgr) : null;
            String pipeClass = pipeline != null ? pipeline.getClass().getSimpleName() : null;
            boolean usingIris = pipeline != null && !pipeClass.toLowerCase().contains("vanilla");

            boolean incompatible = false;
            try {
                incompatible = (boolean) irisCls.getMethod("loadedIncompatiblePack").invoke(null);
            } catch (Exception ignored) {}

            String storedError = extractStoredError(irisCls);
            List<StudioPayloads.ShaderErrorDetail> parsed = storedError != null
                ? GlslErrorParser.parse(List.of(storedError))
                : List.of();

            String profileInfo = null;
            Map<String, String> options = new TreeMap<>();
            Optional<?> currentPackOpt = (Optional<?>) irisCls.getMethod("getCurrentPack").invoke(null);
            if (currentPackOpt != null && currentPackOpt.isPresent()) {
                Object pack = currentPackOpt.get();
                try {
                    Object pInfo = pack.getClass().getMethod("getProfileInfo").invoke(pack);
                    if (pInfo != null) profileInfo = pInfo.toString();
                } catch (Exception ignored) {}

                try {
                    Object spo = pack.getClass().getMethod("getShaderPackOptions").invoke(pack);
                    Object optVals = spo.getClass().getMethod("getOptionValues").invoke(spo);
                    Object mutVals = optVals.getClass().getMethod("mutableCopy").invoke(optVals);
                    Map<String, Boolean> bools = (Map<String, Boolean>) mutVals.getClass().getMethod("getBooleanValues").invoke(mutVals);
                    Map<String, String> strs = (Map<String, String>) mutVals.getClass().getMethod("getStringValues").invoke(mutVals);
                    if (bools != null) {
                        for (Map.Entry<String, Boolean> e : bools.entrySet()) {
                            options.put(e.getKey(), String.valueOf(e.getValue()));
                        }
                    }
                    if (strs != null) {
                        options.putAll(strs);
                    }
                } catch (Exception ignored) {}
            }

            return new StudioPayloads.ShaderStatusSummary(
                true, enabled, currentPack, pipeClass, usingIris, incompatible, profileInfo,
                options, available, storedError, parsed
            );
        } catch (Exception e) {
            return new StudioPayloads.ShaderStatusSummary(
                true, false, null, null, false, false, null, Map.of(), available,
                "Failed to inspect Iris state: " + e.getMessage(), List.of()
            );
        }
    }

    @SuppressWarnings("unchecked")
    public StudioPayloads.ShaderReloadResult reloadShader(
        String packName,
        Boolean enabled,
        Map<String, String> optionOverrides,
        boolean resetOptions
    ) {
        if (!FabricLoader.getInstance().isModLoaded("iris")) {
            return new StudioPayloads.ShaderReloadResult(
                false, packName, 0, null, false, false, null, List.of(), List.of(),
                Map.of(), "Iris shader mod is not loaded in this instance."
            );
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return new StudioPayloads.ShaderReloadResult(
                false, packName, 0, null, false, false, null, List.of(), List.of(),
                Map.of(), "MinecraftClient instance not available."
            );
        }

        LiveErrorRingBuffer errBuf = BridgeRuntimeHooks.getErrorBuffer();
        long beforeErrId = errBuf != null ? errBuf.latestId() : 0L;
        Map<String, String> appliedOpts = optionOverrides != null ? new LinkedHashMap<>(optionOverrides) : Map.of();

        try {
            record ReloadExec(
                String resolvedPack,
                boolean wantsEnabled,
                long compileMs,
                String pipelineClass,
                boolean usingIris,
                String storedError,
                String runtimeErr
            ) {}

            ReloadExec exec = LiveThreadExecutor.runOnClientSync(client, () -> {
                long t0 = System.currentTimeMillis();
                try {
                    Class<?> irisCls = Class.forName(IRIS_CLASS);
                    Object cfg = irisCls.getMethod("getIrisConfig").invoke(null);

                    String targetPack = null;
                    if (packName != null) {
                        String trimmed = packName.trim();
                        if (trimmed.isEmpty() || trimmed.equalsIgnoreCase("OFF") || trimmed.equalsIgnoreCase("NONE")) {
                            cfg.getClass().getMethod("setShadersEnabled", boolean.class).invoke(cfg, false);
                        } else {
                            String resolved = resolvePackName(trimmed, scanAvailablePacks());
                            cfg.getClass().getMethod("setShaderPackName", String.class).invoke(cfg, resolved);
                            cfg.getClass().getMethod("setShadersEnabled", boolean.class).invoke(cfg, enabled == null || enabled);
                            targetPack = resolved;
                        }
                    } else if (enabled != null) {
                        cfg.getClass().getMethod("setShadersEnabled", boolean.class).invoke(cfg, enabled);
                    }
                    cfg.getClass().getMethod("save").invoke(cfg);

                    if (resetOptions) {
                        irisCls.getMethod("resetShaderPackOptionsOnNextReload").invoke(null);
                    }
                    Map<String, String> queue = (Map<String, String>) irisCls.getMethod("getShaderPackOptionQueue").invoke(null);
                    if (queue != null) {
                        queue.clear();
                        if (!appliedOpts.isEmpty()) {
                            queue.putAll(appliedOpts);
                        }
                    }

                    irisCls.getMethod("reload").invoke(null);
                    long compileMs = Math.max(0L, System.currentTimeMillis() - t0);

                    boolean wantsEnabled = (boolean) cfg.getClass().getMethod("areShadersEnabled").invoke(cfg);
                    if (targetPack == null) {
                        Object pNameObj = irisCls.getMethod("getCurrentPackName").invoke(null);
                        if (pNameObj != null && !pNameObj.toString().isBlank()) {
                            targetPack = pNameObj.toString();
                        } else {
                            Optional<?> optName = (Optional<?>) cfg.getClass().getMethod("getShaderPackName").invoke(cfg);
                            if (optName != null && optName.isPresent()) {
                                targetPack = String.valueOf(optName.get());
                            }
                        }
                    }

                    Object pipeMgr = irisCls.getMethod("getPipelineManager").invoke(null);
                    Object pipeline = pipeMgr != null ? pipeMgr.getClass().getMethod("getPipelineNullable").invoke(pipeMgr) : null;
                    String pipeClass = pipeline != null ? pipeline.getClass().getSimpleName() : null;
                    boolean usingIris = pipeline != null && !pipeClass.toLowerCase().contains("vanilla");
                    String stored = extractStoredError(irisCls);

                    return new ReloadExec(targetPack, wantsEnabled, compileMs, pipeClass, usingIris, stored, null);
                } catch (Throwable t) {
                    Throwable cause = t.getCause() != null ? t.getCause() : t;
                    long compileMs = Math.max(0L, System.currentTimeMillis() - t0);
                    return new ReloadExec(packName, enabled == null || enabled, compileMs, null, false,
                        cause.getClass().getSimpleName() + ": " + cause.getMessage(), cause.getMessage());
                }
            }, 20);

            List<String> newLogLines = new ArrayList<>();
            if (errBuf != null) {
                for (LiveErrorRingBuffer.CapturedError ce : errBuf.query(beforeErrId, 50)) {
                    newLogLines.add("[" + ce.level() + "/" + ce.logger() + "] " + ce.exceptionClass() + ": " + ce.message());
                }
            }
            List<String> parseInputs = new ArrayList<>(newLogLines);
            if (exec.storedError() != null) {
                parseInputs.add(0, exec.storedError());
            }
            List<StudioPayloads.ShaderErrorDetail> parsedErrors = GlslErrorParser.parse(parseInputs);
            boolean fallbackToVanilla = exec.wantsEnabled() && (!exec.usingIris() || exec.storedError() != null);
            boolean ok = exec.runtimeErr() == null && exec.storedError() == null && (!exec.wantsEnabled() || exec.usingIris());

            String summaryErr = exec.runtimeErr() != null ? exec.runtimeErr() : exec.storedError();
            if (summaryErr == null && fallbackToVanilla) {
                summaryErr = "Iris fell back to VanillaRenderingPipeline (" + exec.pipelineClass() + ")";
            }

            return new StudioPayloads.ShaderReloadResult(
                ok,
                exec.resolvedPack(),
                exec.compileMs(),
                exec.pipelineClass(),
                exec.usingIris(),
                fallbackToVanilla,
                exec.storedError(),
                parsedErrors,
                newLogLines,
                appliedOpts,
                summaryErr
            );
        } catch (Exception e) {
            return new StudioPayloads.ShaderReloadResult(
                false, packName, 0, null, false, false, null, List.of(), List.of(),
                appliedOpts, "Shader reload failed: " + e.getMessage()
            );
        }
    }

    public List<String> scanAvailablePacks() {
        List<String> packs = new ArrayList<>();
        try {
            Path dir = FabricLoader.getInstance().getGameDir().resolve("shaderpacks");
            if (Files.isDirectory(dir)) {
                try (var stream = Files.list(dir)) {
                    packs = stream
                        .filter(p -> {
                            String name = p.getFileName().toString();
                            return name.endsWith(".zip") || (Files.isDirectory(p) && Files.isDirectory(p.resolve("shaders")));
                        })
                        .map(p -> p.getFileName().toString())
                        .sorted()
                        .toList();
                }
            }
        } catch (Exception ignored) {}
        return packs;
    }

    private static String resolvePackName(String requested, List<String> available) {
        for (String p : available) {
            if (p.equalsIgnoreCase(requested) || p.equalsIgnoreCase(requested + ".zip")) {
                return p;
            }
        }
        return requested;
    }

    private static String extractStoredError(Class<?> irisCls) {
        try {
            Optional<?> errOpt = (Optional<?>) irisCls.getMethod("getStoredError").invoke(null);
            if (errOpt != null && errOpt.isPresent()) {
                Object errObj = errOpt.get();
                if (errObj instanceof Throwable th) {
                    StringBuilder sb = new StringBuilder();
                    Throwable cur = th;
                    int depth = 0;
                    while (cur != null && depth++ < 4) {
                        if (sb.length() > 0) sb.append(" | Caused by: ");
                        sb.append(cur.getClass().getSimpleName()).append(": ").append(cur.getMessage());
                        if (cur.getCause() == cur) break;
                        cur = cur.getCause();
                    }
                    return sb.toString();
                }
                return String.valueOf(errObj);
            }
        } catch (Exception ignored) {}
        return null;
    }
}
