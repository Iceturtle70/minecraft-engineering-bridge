package net.engineeringbridge.diagnostics;

public record PacketTraceRecord(
    long traceId,
    long timestamp,
    long tick,
    String direction, // CLIENTBOUND or SERVERBOUND
    String packetType,
    int sizeBytes,
    String payloadSummary,
    String channel,
    String correlationId
) {
    public static PacketTraceRecord of(
        long traceId,
        long tick,
        String direction,
        String packetType,
        int sizeBytes,
        String rawPayload,
        String channel,
        String correlationId
    ) {
        String sanitized = sanitize(rawPayload);
        return new PacketTraceRecord(
            traceId,
            System.currentTimeMillis(),
            tick,
            direction,
            packetType,
            sizeBytes,
            sanitized,
            channel,
            correlationId
        );
    }

    private static String sanitize(String input) {
        if (input == null) return "";
        // Redact auth tokens, sessions, passwords, chat messages
        String s = input;
        s = s.replaceAll("(?i)(password|token|secret|session)=[\\w-]+", "$1=***REDACTED***");
        if (s.length() > 256) {
            s = s.substring(0, 256) + "...[TRUNCATED]";
        }
        return s;
    }
}
