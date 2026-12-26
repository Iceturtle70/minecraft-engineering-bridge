package net.engineeringbridge.adapter.live;

import net.engineeringbridge.gameplay.GuiStateSummary;
import net.engineeringbridge.gameplay.ScreenshotImageProcessor;
import net.engineeringbridge.gameplay.ScreenshotSummary;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

/**
 * Live Minecraft screenshot driver supporting cropped GUI captures and Set-of-Mark annotations.
 */
public final class LiveScreenshotDriver {
    private static final Logger LOGGER = Logger.getLogger("LiveScreenshotDriver");
    private final LiveGuiDriver guiDriver;

    public LiveScreenshotDriver(LiveGuiDriver guiDriver) {
        this.guiDriver = guiDriver;
    }

    public ScreenshotSummary captureScreenshot(
        String filenamePrefix,
        String crop,
        int cropMargin,
        boolean annotate,
        boolean annotateEmptySlots,
        boolean grid
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return ScreenshotSummary.failed("MinecraftClient instance not available.");
        }
        String pfx = (filenamePrefix != null && !filenamePrefix.isBlank()) ? filenamePrefix : "bridge_screenshot";
        String filename = pfx + "_" + System.currentTimeMillis() + ".png";

        boolean needGui = annotate || grid || ("gui".equalsIgnoreCase(crop));
        GuiStateSummary guiState = needGui ? guiDriver.getGuiState() : GuiStateSummary.none();

        try {
            record RawCapture(Path target, int origW, int origH, double scaleFactor) {}
            RawCapture cap = LiveThreadExecutor.runOnClientSync(client, () -> {
                try {
                    Framebuffer fb = client.getFramebuffer();
                    NativeImage img = ScreenshotRecorder.takeScreenshot(fb);
                    Path dir = FabricLoader.getInstance().getGameDir().resolve("screenshots");
                    Files.createDirectories(dir);
                    Path target = dir.resolve(filename);
                    img.writeTo(target);
                    int w = img.getWidth();
                    int h = img.getHeight();
                    img.close();
                    double scale = client.getWindow() != null ? client.getWindow().getScaleFactor() : 1.0;
                    return new RawCapture(target, w, h, scale);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                }
            }, 5);

            if ("full".equalsIgnoreCase(crop) && !annotate && !grid) {
                return ScreenshotSummary.okDetailed(
                    filename,
                    cap.target().toAbsolutePath().toString(),
                    cap.origW(),
                    cap.origH(),
                    cap.origW(),
                    cap.origH(),
                    false,
                    false,
                    cap.scaleFactor(),
                    java.util.Collections.emptyMap()
                );
            }

            BufferedImage bi = ImageIO.read(cap.target().toFile());
            if (bi == null) {
                return ScreenshotSummary.failed("Failed to decode captured PNG image.");
            }
            ScreenshotImageProcessor.ProcessedImage processed = ScreenshotImageProcessor.process(
                bi, guiState, crop, cropMargin, annotate, annotateEmptySlots, grid
            );
            ImageIO.write(processed.image(), "png", cap.target().toFile());
            return ScreenshotSummary.okDetailed(
                filename,
                cap.target().toAbsolutePath().toString(),
                processed.width(),
                processed.height(),
                cap.origW(),
                cap.origH(),
                processed.cropped(),
                processed.annotated(),
                processed.scaleFactor(),
                processed.legend()
            );
        } catch (Exception e) {
            LOGGER.warning("[Gameplay] Failed to capture screenshot: " + e.getMessage());
            return ScreenshotSummary.failed(e.getMessage());
        }
    }
}
