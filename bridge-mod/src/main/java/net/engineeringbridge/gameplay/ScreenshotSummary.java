package net.engineeringbridge.gameplay;

public record ScreenshotSummary(
    boolean success,
    String filename,
    String path,
    int width,
    int height,
    long timestamp,
    String error
) {
    public static ScreenshotSummary ok(String filename, String path, int width, int height) {
        return new ScreenshotSummary(true, filename, path, width, height, System.currentTimeMillis(), null);
    }

    public static ScreenshotSummary failed(String error) {
        return new ScreenshotSummary(false, null, null, 0, 0, System.currentTimeMillis(), error);
    }
}
