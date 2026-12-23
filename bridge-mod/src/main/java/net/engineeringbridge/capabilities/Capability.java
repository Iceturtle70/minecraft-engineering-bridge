package net.engineeringbridge.capabilities;

import java.util.List;

public record Capability(
    String id,
    String name,
    String category,
    String description,
    List<String> parameters,
    String securityLevel,
    String minecraftVersion,
    String status
) {
    public static final String IMPLEMENTED = "IMPLEMENTED";
    public static final String VERIFIED_LIVE = "VERIFIED_LIVE";
    public static final String VERIFIED_MOCK_ONLY = "VERIFIED_MOCK_ONLY";
    public static final String UNSUPPORTED = "UNSUPPORTED";
    public static final String BROKEN = "BROKEN";
    public static final String MISSING = "MISSING";
}
