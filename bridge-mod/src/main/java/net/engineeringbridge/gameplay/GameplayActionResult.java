package net.engineeringbridge.gameplay;

public record GameplayActionResult(
    boolean success,
    String action,
    String message,
    String error,
    Object details
) {
    public static GameplayActionResult ok(String action, String message) {
        return new GameplayActionResult(true, action, message, null, null);
    }

    public static GameplayActionResult ok(String action, String message, Object details) {
        return new GameplayActionResult(true, action, message, null, details);
    }

    public static GameplayActionResult failed(String action, String error) {
        return new GameplayActionResult(false, action, null, error, null);
    }
}
