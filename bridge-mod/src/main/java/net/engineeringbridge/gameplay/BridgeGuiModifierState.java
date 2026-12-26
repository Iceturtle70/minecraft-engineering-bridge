package net.engineeringbridge.gameplay;

/**
 * Pure-JDK thread-safe modifier override state used during synthetic GUI mouse interactions.
 */
public final class BridgeGuiModifierState {
    private static volatile boolean shiftOverride = false;
    private static volatile boolean controlOverride = false;

    private BridgeGuiModifierState() {}

    public static void set(boolean shift, boolean ctrl) {
        shiftOverride = shift;
        controlOverride = ctrl;
    }

    public static void clear() {
        shiftOverride = false;
        controlOverride = false;
    }

    public static boolean isShiftOverride() {
        return shiftOverride;
    }

    public static boolean isControlOverride() {
        return controlOverride;
    }
}
