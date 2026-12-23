package net.engineeringbridge.inspection;

import java.util.Map;

public record DataComponentSummary(
    String componentType,
    String valueString,
    Map<String, String> properties
) {
    public static DataComponentSummary of(String type, String value, Map<String, String> props) {
        return new DataComponentSummary(
            type,
            value != null ? value : "",
            props != null ? Map.copyOf(props) : Map.of()
        );
    }
}
