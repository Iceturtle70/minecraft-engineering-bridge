package net.engineeringbridge.gameplay;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Outcome of semantic GUI selector interaction including matched target coordinates and slot deltas.
 */
public record GuiActResult(
    boolean success,
    String selector,
    String matchedKind,
    double matchedX,
    double matchedY,
    boolean handled,
    String screenBefore,
    String screenAfter,
    String screenTypeAfter,
    String tooltipBefore,
    String tooltipAfter,
    List<Map<String, Object>> slotDeltas,
    String error
) {
    public static GuiActResult failed(String selector, String error) {
        return new GuiActResult(
            false,
            selector,
            null,
            0.0,
            0.0,
            false,
            null,
            null,
            null,
            null,
            null,
            Collections.emptyList(),
            error
        );
    }
}
