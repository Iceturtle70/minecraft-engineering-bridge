package net.engineeringbridge.diagnostics;

import java.util.List;

/**
 * Live JVM SpongeMixin inspection payloads (Pure JDK, populated via LiveMixinInspector in Fabric runtime).
 */
public final class MixinInspectionPayloads {
    private MixinInspectionPayloads() {}

    public record AppliedMixinInfo(
        String mixinClass,
        String mixinName,
        String configName,
        String ownerModId,
        int priority,
        String phase,
        List<String> targets
    ) {}

    public record MixinInspectionResponse(
        String targetClass,
        String resolvedInternalName,
        int count,
        List<AppliedMixinInfo> mixins,
        String error
    ) {}
}
