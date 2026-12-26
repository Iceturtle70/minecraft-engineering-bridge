package net.engineeringbridge.studio;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Pure-JDK visual verification analyzer computing pixel/luma/clipping metrics and amplified diff overlays.
 */
public final class ImageDiffAnalyzer {
    private ImageDiffAnalyzer() {}

    public static StudioPayloads.ImageDiffResult compare(
        String beforePathStr,
        String afterPathStr,
        boolean writeDiffImage,
        String diffOutputPathStr,
        int pixelThreshold
    ) {
        if (beforePathStr == null || beforePathStr.isBlank() || afterPathStr == null || afterPathStr.isBlank()) {
            return StudioPayloads.ImageDiffResult.failed("before_path and after_path are required");
        }
        try {
            Path beforePath = Path.of(beforePathStr).toAbsolutePath().normalize();
            Path afterPath = Path.of(afterPathStr).toAbsolutePath().normalize();
            if (!Files.exists(beforePath)) {
                return StudioPayloads.ImageDiffResult.failed("before_path not found: " + beforePath);
            }
            if (!Files.exists(afterPath)) {
                return StudioPayloads.ImageDiffResult.failed("after_path not found: " + afterPath);
            }
            BufferedImage imgA = ImageIO.read(beforePath.toFile());
            BufferedImage imgB = ImageIO.read(afterPath.toFile());
            if (imgA == null || imgB == null) {
                return StudioPayloads.ImageDiffResult.failed("Could not decode input PNG images");
            }
            if (imgA.getWidth() != imgB.getWidth() || imgA.getHeight() != imgB.getHeight()) {
                return StudioPayloads.ImageDiffResult.failed(
                    "Image dimension mismatch: " + imgA.getWidth() + "x" + imgA.getHeight()
                        + " vs " + imgB.getWidth() + "x" + imgB.getHeight()
                );
            }

            int w = imgA.getWidth();
            int h = imgA.getHeight();
            long totalPixels = (long) w * h;
            if (totalPixels <= 0) {
                return StudioPayloads.ImageDiffResult.failed("Empty image dimensions");
            }
            int threshold = Math.max(0, Math.min(pixelThreshold, 255));

            double sqErrSum = 0.0;
            double absErrSum = 0.0;
            long changedPixels = 0L;
            double lumaSumA = 0.0;
            double lumaSumB = 0.0;
            long clipHighA = 0L;
            long clipHighB = 0L;
            long clipLowA = 0L;
            long clipLowB = 0L;

            BufferedImage diffImg = writeDiffImage ? new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB) : null;

            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int rgbA = imgA.getRGB(x, y);
                    int rgbB = imgB.getRGB(x, y);

                    int rA = (rgbA >> 16) & 0xFF;
                    int gA = (rgbA >> 8) & 0xFF;
                    int bA = rgbA & 0xFF;

                    int rB = (rgbB >> 16) & 0xFF;
                    int gB = (rgbB >> 8) & 0xFF;
                    int bB = rgbB & 0xFF;

                    int dr = Math.abs(rA - rB);
                    int dg = Math.abs(gA - gB);
                    int db = Math.abs(bA - bB);

                    sqErrSum += (double) dr * dr + (double) dg * dg + (double) db * db;
                    absErrSum += dr + dg + db;
                    int maxDiff = Math.max(dr, Math.max(dg, db));
                    if (maxDiff > threshold) {
                        changedPixels++;
                    }

                    double lumaA = 0.2126 * rA + 0.7152 * gA + 0.0722 * bA;
                    double lumaB = 0.2126 * rB + 0.7152 * gB + 0.0722 * bB;
                    lumaSumA += lumaA;
                    lumaSumB += lumaB;

                    if (lumaA >= 250.0) clipHighA++;
                    if (lumaB >= 250.0) clipHighB++;
                    if (lumaA <= 5.0) clipLowA++;
                    if (lumaB <= 5.0) clipLowB++;

                    if (diffImg != null) {
                        if (maxDiff <= threshold) {
                            int dim = new Color(rB / 3, gB / 3, bB / 3, 255).getRGB();
                            diffImg.setRGB(x, y, dim);
                        } else {
                            int ampR = Math.min(255, 80 + maxDiff * 3);
                            int ampG = maxDiff < 32 ? 200 : 40;
                            diffImg.setRGB(x, y, new Color(ampR, ampG, 20, 255).getRGB());
                        }
                    }
                }
            }

            double mse = sqErrSum / (totalPixels * 3.0);
            double psnr = mse <= 1e-12 ? 99.9 : Math.min(99.9, 10.0 * Math.log10((255.0 * 255.0) / mse));
            double meanAbs = absErrSum / (totalPixels * 3.0);
            double pctChanged = (changedPixels * 100.0) / totalPixels;

            String diffOut = null;
            if (diffImg != null) {
                Path target = (diffOutputPathStr != null && !diffOutputPathStr.isBlank())
                    ? Path.of(diffOutputPathStr).toAbsolutePath().normalize()
                    : afterPath.resolveSibling(stripPng(afterPath.getFileName().toString()) + "_diff.png");
                if (target.getParent() != null) {
                    Files.createDirectories(target.getParent());
                }
                ImageIO.write(diffImg, "png", target.toFile());
                diffOut = target.toString();
            }

            return new StudioPayloads.ImageDiffResult(
                true,
                w,
                h,
                round3(mse),
                round3(psnr),
                round3(meanAbs),
                round3(pctChanged),
                round3(lumaSumA / totalPixels),
                round3(lumaSumB / totalPixels),
                round3((clipHighA * 100.0) / totalPixels),
                round3((clipHighB * 100.0) / totalPixels),
                round3((clipLowA * 100.0) / totalPixels),
                round3((clipLowB * 100.0) / totalPixels),
                diffOut,
                null
            );
        } catch (Exception e) {
            return StudioPayloads.ImageDiffResult.failed("Image diff failed: " + e.getMessage());
        }
    }

    private static String stripPng(String name) {
        return name.toLowerCase().endsWith(".png") ? name.substring(0, name.length() - 4) : name;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
