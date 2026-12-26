package net.engineeringbridge.studio;

import java.util.List;
import java.util.Map;

/**
 * Pure-JDK immutable DTOs for Bridge 5.1 Live Creative Studio endpoints.
 */
public final class StudioPayloads {
    private StudioPayloads() {}

    public record ShaderErrorDetail(
        String file,
        int line,
        String stage,
        String message
    ) {}

    public record ShaderStatusSummary(
        boolean irisInstalled,
        boolean shadersEnabled,
        String currentPack,
        String pipelineClass,
        boolean usingIrisPipeline,
        boolean incompatiblePack,
        String profileInfo,
        Map<String, String> options,
        List<String> availablePacks,
        String storedError,
        List<ShaderErrorDetail> parsedErrors
    ) {}

    public record ShaderReloadResult(
        boolean success,
        String packName,
        long compileMs,
        String pipelineClass,
        boolean usingIrisPipeline,
        boolean fallbackToVanilla,
        String storedError,
        List<ShaderErrorDetail> parsedErrors,
        List<String> newLogErrors,
        Map<String, String> appliedOptions,
        String error
    ) {}

    public record PackEntry(
        String id,
        String displayName,
        boolean enabled,
        boolean required,
        String kind
    ) {}

    public record PacksListSummary(
        List<PackEntry> resourcePacks,
        List<PackEntry> dataPacks,
        String resourcePackDir,
        String dataPackDir
    ) {}

    public record PackReloadResult(
        boolean success,
        String kind,
        long reloadMs,
        List<String> enabledPacks,
        List<String> newErrors,
        List<String> missingTextures,
        String error
    ) {}

    public record ImageDiffResult(
        boolean success,
        int width,
        int height,
        double mse,
        double psnrDb,
        double meanAbsDiff,
        double changedPixelsPercent,
        double beforeMeanLuma,
        double afterMeanLuma,
        double beforeClippedHighPercent,
        double afterClippedHighPercent,
        double beforeClippedLowPercent,
        double afterClippedLowPercent,
        String diffImagePath,
        String error
    ) {
        public static ImageDiffResult failed(String error) {
            return new ImageDiffResult(false, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, null, error);
        }
    }
}
