package net.engineeringbridge.world.perception;

public record PerceptionMetadata(
    String status,      // VERIFIED, NOT_LOADED, NOT_ACCESSIBLE, NOT_SUPPORTED, STALE, ERROR
    long timestamp,
    String dimension,
    String provenance,  // CLIENT_LOCAL, SERVER_INTEGRATED, MOCK
    String message
) {
    public static final String STATUS_VERIFIED = "VERIFIED";
    public static final String STATUS_NOT_LOADED = "NOT_LOADED";
    public static final String STATUS_NOT_ACCESSIBLE = "NOT_ACCESSIBLE";
    public static final String STATUS_NOT_SUPPORTED = "NOT_SUPPORTED";
    public static final String STATUS_STALE = "STALE";
    public static final String STATUS_ERROR = "ERROR";

    public static PerceptionMetadata verified(String dimension, String provenance) {
        return new PerceptionMetadata(STATUS_VERIFIED, System.currentTimeMillis(), dimension, provenance, null);
    }

    public static PerceptionMetadata notLoaded(String dimension, String message) {
        return new PerceptionMetadata(STATUS_NOT_LOADED, System.currentTimeMillis(), dimension, "CLIENT_LOCAL", message);
    }

    public static PerceptionMetadata notAccessible(String dimension, String message) {
        return new PerceptionMetadata(STATUS_NOT_ACCESSIBLE, System.currentTimeMillis(), dimension, "CLIENT_LOCAL", message);
    }

    public static PerceptionMetadata notSupported(String message) {
        return new PerceptionMetadata(STATUS_NOT_SUPPORTED, System.currentTimeMillis(), "unknown", "CLIENT_LOCAL", message);
    }

    public static PerceptionMetadata error(String message) {
        return new PerceptionMetadata(STATUS_ERROR, System.currentTimeMillis(), "unknown", "ERROR", message);
    }

    public String toJson() {
        return "{\"status\":\"" + status + "\",\"timestamp\":" + timestamp + ",\"dimension\":\"" + dimension + "\",\"provenance\":\"" + provenance + "\",\"message\":" + (message != null ? "\"" + message.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" : "null") + "}";
    }
}
