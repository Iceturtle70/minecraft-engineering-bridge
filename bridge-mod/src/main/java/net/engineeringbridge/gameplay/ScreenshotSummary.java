package net.engineeringbridge.gameplay;

import java.util.Collections;
import java.util.Map;

public record ScreenshotSummary(
    boolean success,
    String filename,
    String path,
    int width,
    int height,
    long timestamp,
    String error,
    int originalWidth,
    int originalHeight,
    boolean cropped,
    boolean annotated,
    double scaleFactor,
    Map<String, String> legend
) {
    public ScreenshotSummary(
        boolean success,
        String filename,
        String path,
        int width,
        int height,
        long timestamp,
        String error
    ) {
        this(success, filename, path, width, height, timestamp, error, width, height, false, false, 1.0, Collections.emptyMap());
    }

    public static ScreenshotSummary ok(String filename, String path, int width, int height) {
        return new ScreenshotSummary(
            true, filename, path, width, height, System.currentTimeMillis(), null,
            width, height, false, false, 1.0, Collections.emptyMap()
        );
    }

    public static ScreenshotSummary okDetailed(
        String filename,
        String path,
        int width,
        int height,
        int originalWidth,
        int originalHeight,
        boolean cropped,
        boolean annotated,
        double scaleFactor,
        Map<String, String> legend
    ) {
        return new ScreenshotSummary(
            true, filename, path, width, height, System.currentTimeMillis(), null,
            originalWidth, originalHeight, cropped, annotated, scaleFactor,
            legend != null ? legend : Collections.emptyMap()
        );
    }

    public static ScreenshotSummary failed(String error) {
        return new ScreenshotSummary(
            false, null, null, 0, 0, System.currentTimeMillis(), error,
            0, 0, false, false, 1.0, Collections.emptyMap()
        );
    }
}
