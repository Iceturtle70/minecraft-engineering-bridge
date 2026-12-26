package net.engineeringbridge.gameplay;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Pure-JDK GUI screenshot cropper and Set-of-Mark annotation overlay renderer.
 */
public final class ScreenshotImageProcessor {
    public record ProcessedImage(
        BufferedImage image,
        int width,
        int height,
        boolean cropped,
        boolean annotated,
        double scaleFactor,
        Map<String, String> legend
    ) {}

    private ScreenshotImageProcessor() {}

    public static ProcessedImage process(
        BufferedImage src,
        GuiStateSummary gui,
        String crop,
        int cropMargin,
        boolean annotate,
        boolean annotateEmptySlots,
        boolean grid
    ) {
        if (src == null) {
            throw new IllegalArgumentException("Source image cannot be null");
        }
        int origW = src.getWidth();
        int origH = src.getHeight();
        double scaleX = (gui != null && gui.screenWidth() > 0) ? ((double) origW / gui.screenWidth()) : 1.0;
        double scaleY = (gui != null && gui.screenHeight() > 0) ? ((double) origH / gui.screenHeight()) : 1.0;

        int cropX = 0;
        int cropY = 0;
        int cropW = origW;
        int cropH = origH;
        boolean didCrop = false;

        if ("gui".equalsIgnoreCase(crop) && gui != null && gui.hasActiveScreen()) {
            Integer gx = gui.guiLeft();
            Integer gy = gui.guiTop();
            Integer gw = gui.backgroundWidth();
            Integer gh = gui.backgroundHeight();

            if (gx != null && gy != null && gw != null && gh != null && gw > 0 && gh > 0) {
                int minG = Integer.MAX_VALUE;
                int minGy = Integer.MAX_VALUE;
                int maxGx = Integer.MIN_VALUE;
                int maxGy = Integer.MIN_VALUE;

                minG = Math.min(minG, gx);
                minGy = Math.min(minGy, gy);
                maxGx = Math.max(maxGx, gx + gw);
                maxGy = Math.max(maxGy, gy + gh);
                for (GuiWidgetSummary w : gui.widgets()) {
                    if (!w.visible()) continue;
                    minG = Math.min(minG, w.x());
                    minGy = Math.min(minGy, w.y());
                    maxGx = Math.max(maxGx, w.x() + w.width());
                    maxGy = Math.max(maxGy, w.y() + w.height());
                }
                int margin = Math.max(0, cropMargin);
                int px1 = (int) Math.floor((minG - margin) * scaleX);
                int py1 = (int) Math.floor((minGy - margin) * scaleY);
                int px2 = (int) Math.ceil((maxGx + margin) * scaleX);
                int py2 = (int) Math.ceil((maxGy + margin) * scaleY);
                cropX = Math.max(0, Math.min(px1, origW - 1));
                cropY = Math.max(0, Math.min(py1, origH - 1));
                int clampedX2 = Math.max(cropX + 1, Math.min(px2, origW));
                int clampedY2 = Math.max(cropY + 1, Math.min(py2, origH));
                cropW = clampedX2 - cropX;
                cropH = clampedY2 - cropY;
                didCrop = (cropX > 0 || cropY > 0 || cropW < origW || cropH < origH);
            } else if (!gui.widgets().isEmpty()) {
                int minX = Integer.MAX_VALUE;
                int minY = Integer.MAX_VALUE;
                int maxX = Integer.MIN_VALUE;
                int maxY = Integer.MIN_VALUE;
                for (GuiWidgetSummary w : gui.widgets()) {
                    if (!w.visible()) continue;
                    minX = Math.min(minX, w.x());
                    minY = Math.min(minY, w.y());
                    maxX = Math.max(maxX, w.x() + w.width());
                    maxY = Math.max(maxY, w.y() + w.height());
                }
                if (minX < maxX && minY < maxY) {
                    int margin = Math.max(0, cropMargin);
                    cropX = Math.max(0, (int) Math.floor((minX - margin) * scaleX));
                    cropY = Math.max(0, (int) Math.floor((minY - margin) * scaleY));
                    int x2 = Math.min(origW, (int) Math.ceil((maxX + margin) * scaleX));
                    int y2 = Math.min(origH, (int) Math.ceil((maxY + margin) * scaleY));
                    cropW = Math.max(1, x2 - cropX);
                    cropH = Math.max(1, y2 - cropY);
                    didCrop = true;
                }
            }
        }

        BufferedImage out = new BufferedImage(cropW, cropH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.drawImage(src, 0, 0, cropW, cropH, cropX, cropY, cropX + cropW, cropY + cropH, null);

        Map<String, String> legend = new LinkedHashMap<>();

        if (grid) {
            int stepX = Math.max(8, (int) Math.round(16.0 * scaleX));
            int stepY = Math.max(8, (int) Math.round(16.0 * scaleY));
            g.setColor(new Color(255, 255, 255, 55));
            g.setStroke(new BasicStroke(1.0f));
            for (int x = 0; x < cropW; x += stepX) {
                g.drawLine(x, 0, x, cropH);
            }
            for (int y = 0; y < cropH; y += stepY) {
                g.drawLine(0, y, cropW, y);
            }
        }

        if (annotate && gui != null && gui.hasActiveScreen()) {
            g.setFont(new Font(Font.MONOSPACED, Font.BOLD, Math.max(10, (int) Math.round(9.0 * Math.min(scaleX, scaleY)))));
            g.setStroke(new BasicStroke(Math.max(1.5f, (float) scaleX)));

            for (GuiWidgetSummary w : gui.widgets()) {
                if (!w.visible()) continue;
                int rx = (int) Math.round(w.x() * scaleX) - cropX;
                int ry = (int) Math.round(w.y() * scaleY) - cropY;
                int rw = Math.max(2, (int) Math.round(w.width() * scaleX));
                int rh = Math.max(2, (int) Math.round(w.height() * scaleY));
                if (rx + rw < 0 || ry + rh < 0 || rx >= cropW || ry >= cropH) continue;

                String label = "W" + w.index();
                String desc = (w.tooltip() != null && !w.tooltip().isBlank())
                    ? w.tooltip().replace('\n', ' ')
                    : (!w.text().isBlank() ? w.text() : w.type());
                legend.put(label, desc + " @(" + w.x() + "," + w.y() + ")");

                g.setColor(new Color(0, 220, 255, 220));
                g.drawRect(rx, ry, rw, rh);
                g.setColor(new Color(0, 40, 60, 210));
                g.fillRect(rx, Math.max(0, ry - 12), Math.max(20, label.length() * 8 + 4), 12);
                g.setColor(new Color(140, 245, 255));
                g.drawString(label, rx + 2, Math.max(10, ry - 2));
            }

            if (gui.guiLeft() != null && gui.guiTop() != null) {
                for (GuiSlotSummary s : gui.slots()) {
                    boolean empty = (s.item() == null || s.item().isEmpty());
                    if (empty && !annotateEmptySlots) continue;
                    int rx = (int) Math.round((gui.guiLeft() + s.x()) * scaleX) - cropX;
                    int ry = (int) Math.round((gui.guiTop() + s.y()) * scaleY) - cropY;
                    int sw = Math.max(4, (int) Math.round(16.0 * scaleX));
                    int sh = Math.max(4, (int) Math.round(16.0 * scaleY));
                    if (rx + sw < 0 || ry + sh < 0 || rx >= cropW || ry >= cropH) continue;

                    String label = "S" + s.slotId();
                    String desc = empty ? "empty" : (s.item().itemId() + " x" + s.item().count());
                    legend.put(label, desc);

                    g.setColor(empty ? new Color(180, 180, 180, 140) : new Color(100, 255, 110, 220));
                    g.drawRect(rx, ry, sw, sh);
                    g.setColor(new Color(10, 45, 15, 200));
                    g.fillRect(rx, ry, Math.max(18, label.length() * 7 + 3), 11);
                    g.setColor(new Color(180, 255, 180));
                    g.drawString(label, rx + 1, ry + 10);
                }
            }
        }

        g.dispose();
        return new ProcessedImage(out, cropW, cropH, didCrop, annotate, scaleX, legend);
    }
}
