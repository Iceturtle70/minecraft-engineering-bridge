package net.engineeringbridge.compat;

import net.engineeringbridge.diagnostics.MixinInspectionPayloads;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.mixin.transformer.Config;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Live JVM SpongeMixin inspector resolving Yarn/Intermediary class names to active mixins and owning mods.
 * Inspects live MixinProcessor configs (configs/pendingConfigs -> mixinMapping/mixins) directly soModernFix
 * ClassInfo cache eviction after startup does not hide applied mixins.
 */
public final class LiveMixinInspector {
    private static final Map<String, String[]> KNOWN_ALIASES = Map.ofEntries(
        Map.entry("HandledScreen", new String[]{"net/minecraft/client/gui/screen/ingame/HandledScreen", "net/minecraft/class_465"}),
        Map.entry("InventoryScreen", new String[]{"net/minecraft/client/gui/screen/ingame/InventoryScreen", "net/minecraft/class_490"}),
        Map.entry("CreativeInventoryScreen", new String[]{"net/minecraft/client/gui/screen/ingame/CreativeInventoryScreen", "net/minecraft/class_481"}),
        Map.entry("GenericContainerScreen", new String[]{"net/minecraft/client/gui/screen/ingame/GenericContainerScreen", "net/minecraft/class_476"}),
        Map.entry("TitleScreen", new String[]{"net/minecraft/client/gui/screen/TitleScreen", "net/minecraft/class_442"}),
        Map.entry("Screen", new String[]{"net/minecraft/client/gui/screen/Screen", "net/minecraft/class_437"}),
        Map.entry("MinecraftClient", new String[]{"net/minecraft/client/MinecraftClient", "net/minecraft/class_310"}),
        Map.entry("ClientConnection", new String[]{"net/minecraft/network/ClientConnection", "net/minecraft/class_2535"}),
        Map.entry("InputUtil", new String[]{"net/minecraft/client/util/InputUtil", "net/minecraft/class_3675"}),
        Map.entry("ClientPlayerEntity", new String[]{"net/minecraft/client/network/ClientPlayerEntity", "net/minecraft/class_746"}),
        Map.entry("PlayerEntity", new String[]{"net/minecraft/entity/player/PlayerEntity", "net/minecraft/class_1657"}),
        Map.entry("World", new String[]{"net/minecraft/world/World", "net/minecraft/class_1937"}),
        Map.entry("ServerWorld", new String[]{"net/minecraft/server/world/ServerWorld", "net/minecraft/class_3218"})
    );

    private LiveMixinInspector() {}

    public static MixinInspectionPayloads.MixinInspectionResponse inspect(String targetClass, String modIdFilter) {
        String rawTarget = (targetClass != null && !targetClass.isBlank()) ? targetClass.trim() : "HandledScreen";
        boolean wildcard = "*".equals(rawTarget);
        try {
            Set<String> candidates = resolveCandidateNames(rawTarget);
            String lowerNeedle = rawTarget.replace('.', '/').toLowerCase(Locale.ROOT);
            Map<String, MixinInspectionPayloads.AppliedMixinInfo> deduped = new LinkedHashMap<>();
            String firstResolved = candidates.isEmpty() ? rawTarget : candidates.iterator().next();
            boolean foundFirstResolved = false;

            // 1. Primary path: read initialized MixinConfigs from live MixinProcessor (unaffected by ModernFix ClassInfo cleanup)
            for (IMixinConfig cfg : collectLiveMixinConfigs()) {
                String matchedTarget = collectMatchingFromConfig(cfg, wildcard, candidates, lowerNeedle, modIdFilter, deduped);
                if (!foundFirstResolved && matchedTarget != null) {
                    firstResolved = matchedTarget;
                    foundFirstResolved = true;
                }
            }

            // 2. Fallback/supplement: ClassInfo cache lookup if still populated
            Set<String> cacheTargets = new LinkedHashSet<>(candidates);
            for (IMixinConfig cfg : collectLiveMixinConfigs()) {
                Set<String> targets = cfg.getTargets();
                if (targets == null) {
                    continue;
                }
                for (String t : targets) {
                    if (t != null && (wildcard || t.replace('.', '/').toLowerCase(Locale.ROOT).contains(lowerNeedle))) {
                        cacheTargets.add(t);
                    }
                }
            }
            for (String target : cacheTargets) {
                Set<IMixinInfo> applied = Mixins.getMixinsForClass(target);
                if (applied == null || applied.isEmpty()) {
                    continue;
                }
                if (!foundFirstResolved) {
                    firstResolved = target;
                    foundFirstResolved = true;
                }
                for (IMixinInfo info : applied) {
                    recordMixinInfo(info, info.getConfig(), target, modIdFilter, deduped);
                }
            }

            List<MixinInspectionPayloads.AppliedMixinInfo> list = new ArrayList<>(deduped.values());
            list.sort((a, b) -> Integer.compare(b.priority(), a.priority()));
            return new MixinInspectionPayloads.MixinInspectionResponse(rawTarget, firstResolved, list.size(), list, null);
        } catch (Throwable t) {
            return new MixinInspectionPayloads.MixinInspectionResponse(
                rawTarget, rawTarget, 0, List.of(), "Live Mixin inspection failed: " + t.getMessage()
            );
        }
    }

    private static List<IMixinConfig> collectLiveMixinConfigs() {
        Map<String, IMixinConfig> byName = new LinkedHashMap<>();
        try {
            Object transformer = MixinEnvironment.getCurrentEnvironment().getActiveTransformer();
            Object processor = findProcessor(transformer, 0);
            if (processor != null) {
                addConfigsFromField(processor, "configs", byName);
                addConfigsFromField(processor, "pendingConfigs", byName);
            }
        } catch (Throwable ignored) {}

        try {
            for (Config cfg : Mixins.getConfigs()) {
                IMixinConfig mcfg = cfg != null ? cfg.getConfig() : null;
                if (mcfg != null) {
                    byName.putIfAbsent(mcfg.getName(), mcfg);
                }
            }
        } catch (Throwable ignored) {}
        return new ArrayList<>(byName.values());
    }

    private static Object findProcessor(Object obj, int depth) {
        if (obj == null || depth > 2) {
            return null;
        }
        String clsName = obj.getClass().getName();
        if (clsName.endsWith("MixinProcessor")) {
            return obj;
        }
        Object direct = readField(obj, "processor");
        if (direct != null) {
            return direct;
        }
        for (String delegateField : new String[]{"delegate", "transformer", "wrapped"}) {
            Object inner = readField(obj, delegateField);
            if (inner != null) {
                Object found = findProcessor(inner, depth + 1);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void addConfigsFromField(Object target, String fieldName, Map<String, IMixinConfig> byName) {
        Object val = readField(target, fieldName);
        if (val instanceof Collection<?> col) {
            for (Object item : col) {
                if (item instanceof IMixinConfig mcfg) {
                    byName.putIfAbsent(mcfg.getName(), mcfg);
                } else if (item instanceof Config wrapper && wrapper.getConfig() != null) {
                    byName.putIfAbsent(wrapper.getConfig().getName(), wrapper.getConfig());
                }
            }
        }
    }

    private static String collectMatchingFromConfig(
        IMixinConfig cfg,
        boolean wildcard,
        Set<String> candidates,
        String lowerNeedle,
        String modIdFilter,
        Map<String, MixinInspectionPayloads.AppliedMixinInfo> deduped
    ) {
        String firstMatched = null;

        // Read MixinConfig.mixinMapping directly (read-only; NEVER call MixinConfig.getMixinsFor, which mutates the map)
        Object mappingObj = readField(cfg, "mixinMapping");
        if (mappingObj instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String mapTarget) || !(entry.getValue() instanceof Collection<?> infos)) {
                    continue;
                }
                for (Object item : infos) {
                    if (item instanceof IMixinInfo info) {
                        String matched = matchTarget(info, mapTarget, wildcard, candidates, lowerNeedle);
                        if (matched != null) {
                            if (firstMatched == null) firstMatched = matched;
                            recordMixinInfo(info, cfg, matched, modIdFilter, deduped);
                        }
                    }
                }
            }
        }

        // Also scan MixinConfig.mixins list in case any mixin was stored outside mixinMapping
        Object mixinsList = readField(cfg, "mixins");
        if (mixinsList instanceof Collection<?> infos) {
            for (Object item : infos) {
                if (item instanceof IMixinInfo info) {
                    String matched = matchTarget(info, null, wildcard, candidates, lowerNeedle);
                    if (matched != null) {
                        if (firstMatched == null) firstMatched = matched;
                        recordMixinInfo(info, cfg, matched, modIdFilter, deduped);
                    }
                }
            }
        }
        return firstMatched;
    }

    private static String matchTarget(
        IMixinInfo info,
        String mappingKey,
        boolean wildcard,
        Set<String> candidates,
        String lowerNeedle
    ) {
        Set<String> targetStrings = new LinkedHashSet<>();
        if (mappingKey != null && !mappingKey.isBlank()) {
            targetStrings.add(mappingKey);
        }
        try {
            List<String> tcs = info.getTargetClasses();
            if (tcs != null) {
                targetStrings.addAll(tcs);
            }
        } catch (Throwable ignored) {}

        for (String t : targetStrings) {
            String slash = t.replace('.', '/');
            String dot = slash.replace('/', '.');
            if (wildcard) {
                return slash;
            }
            if (candidates.contains(slash) || candidates.contains(dot) || slash.toLowerCase(Locale.ROOT).contains(lowerNeedle)) {
                return slash;
            }
        }
        return null;
    }

    private static void recordMixinInfo(
        IMixinInfo info,
        IMixinConfig cfg,
        String fallbackTarget,
        String modIdFilter,
        Map<String, MixinInspectionPayloads.AppliedMixinInfo> deduped
    ) {
        IMixinConfig effectiveCfg = cfg != null ? cfg : info.getConfig();
        String cfgName = effectiveCfg != null ? effectiveCfg.getName() : "";
        String owner = effectiveCfg != null && effectiveCfg.getCleanSourceId() != null
            ? effectiveCfg.getCleanSourceId()
            : inferOwner(cfgName);
        if (modIdFilter != null && !modIdFilter.isBlank() && !modIdFilter.equalsIgnoreCase(owner)) {
            return;
        }
        String key = info.getClassName() + "@" + cfgName;
        if (deduped.containsKey(key)) {
            return;
        }
        List<String> tClasses;
        try {
            List<String> raw = info.getTargetClasses();
            tClasses = (raw != null && !raw.isEmpty()) ? new ArrayList<>(raw) : List.of(fallbackTarget);
        } catch (Throwable ignored) {
            tClasses = List.of(fallbackTarget);
        }
        deduped.put(key, new MixinInspectionPayloads.AppliedMixinInfo(
            info.getClassName(),
            info.getName(),
            cfgName,
            owner,
            info.getPriority(),
            info.getPhase() != null ? info.getPhase().toString() : "DEFAULT",
            tClasses
        ));
    }

    private static Object readField(Object instance, String fieldName) {
        if (instance == null) {
            return null;
        }
        Class<?> cls = instance.getClass();
        while (cls != null && cls != Object.class) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                return f.get(instance);
            } catch (NoSuchFieldException ignored) {
                cls = cls.getSuperclass();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return null;
    }

    private static Set<String> resolveCandidateNames(String rawTarget) {
        Set<String> out = new LinkedHashSet<>();
        String normalizedSlash = rawTarget.replace('.', '/');
        String simple = normalizedSlash.contains("/")
            ? normalizedSlash.substring(normalizedSlash.lastIndexOf('/') + 1)
            : normalizedSlash;

        String[] alias = KNOWN_ALIASES.get(simple);
        if (alias != null) {
            for (String a : alias) {
                out.add(a);
                out.add(a.replace('/', '.'));
            }
        }
        out.add(normalizedSlash);
        out.add(normalizedSlash.replace('/', '.'));

        try {
            FabricLoader fl = FabricLoader.getInstance();
            if (fl != null) {
                MappingResolver mr = fl.getMappingResolver();
                String runtimeNs = mr.getCurrentRuntimeNamespace();
                if (mr.getNamespaces().contains("named")) {
                    String dotName = rawTarget.replace('/', '.');
                    if (alias != null) {
                        dotName = alias[0].replace('/', '.');
                    }
                    String mapped = mr.mapClassName("named", dotName);
                    if (mapped != null && !mapped.isBlank()) {
                        out.add(mapped);
                        out.add(mapped.replace('.', '/'));
                    }
                }
                if (mr.getNamespaces().contains("intermediary") && !"intermediary".equals(runtimeNs) && alias != null) {
                    String mapped = mr.mapClassName("intermediary", alias[1].replace('/', '.'));
                    if (mapped != null && !mapped.isBlank()) {
                        out.add(mapped);
                        out.add(mapped.replace('.', '/'));
                    }
                }
            }
        } catch (Throwable ignored) {}
        return out;
    }

    private static String inferOwner(String configName) {
        if (configName == null || configName.isBlank()) {
            return "unknown";
        }
        String base = configName.replace(".mixins.json", "").replace("-mixins.json", "").replace("mixins.", "");
        return base.isBlank() ? configName : base;
    }
}
