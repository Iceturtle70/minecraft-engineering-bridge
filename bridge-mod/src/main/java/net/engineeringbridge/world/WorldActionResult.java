package net.engineeringbridge.world;

public record WorldActionResult(
    boolean success,
    String action,
    String worldName,
    String status,
    String error
) {
    public static WorldActionResult ok(String action, String worldName, String status) {
        return new WorldActionResult(true, action, worldName, status, null);
    }

    public static WorldActionResult failed(String action, String worldName, String error) {
        return new WorldActionResult(false, action, worldName, "FAILED", error);
    }
}
