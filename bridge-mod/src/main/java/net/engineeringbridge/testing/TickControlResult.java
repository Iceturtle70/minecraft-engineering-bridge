package net.engineeringbridge.testing;

/**
 * Result of ServerTickManager freeze / unfreeze / step / sprint / rate control.
 */
public record TickControlResult(
    boolean success,
    String action,
    boolean frozen,
    boolean stepping,
    boolean sprinting,
    float tickRate,
    long worldTime,
    int ticksAdvanced,
    String message,
    String error
) {
    public static TickControlResult failed(String action, String error) {
        return new TickControlResult(false, action, false, false, false, 20.0f, 0L, 0, null, error);
    }
}
