package net.engineeringbridge.server;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure-JDK RFC-8259 JSON parser and escaper with zero external dependencies.
 * Safe for both Fabric runtime and standalone classpath test execution.
 */
public final class SimpleJsonParser {
    private final String src;
    private int pos;

    private SimpleJsonParser(String src) {
        this.src = src;
        this.pos = 0;
    }

    public static Object parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        SimpleJsonParser parser = new SimpleJsonParser(json);
        Object value = parser.readValue(0);
        parser.skipWhitespace();
        if (parser.pos < parser.src.length()) {
            throw new IllegalArgumentException("Unexpected trailing JSON content at index " + parser.pos);
        }
        return value;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseObject(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        Object parsed = parse(json);
        if (parsed == null) {
            return Collections.emptyMap();
        }
        if (!(parsed instanceof Map<?, ?> map)) {
            throw new IllegalArgumentException("Expected JSON object");
        }
        return (Map<String, Object>) map;
    }

    public static Map<String, Object> parseObjectSafe(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyMap();
        }
        try {
            return parseObject(json);
        } catch (IllegalArgumentException e) {
            return Collections.emptyMap();
        }
    }

    public static String getString(Map<String, Object> map, String key) {
        if (map == null || key == null) {
            return null;
        }
        Object val = map.get(key);
        if (val == null) {
            return null;
        }
        return String.valueOf(val);
    }

    public static boolean getBoolean(Map<String, Object> map, String key, boolean def) {
        if (map == null || key == null || !map.containsKey(key) || map.get(key) == null) {
            return def;
        }
        Object val = map.get(key);
        if (val instanceof Boolean b) {
            return b;
        }
        if (val instanceof String s) {
            return Boolean.parseBoolean(s.trim());
        }
        if (val instanceof Number n) {
            return n.intValue() != 0;
        }
        return def;
    }

    public static int getInt(Map<String, Object> map, String key, int def) {
        if (map == null || key == null || !map.containsKey(key) || map.get(key) == null) {
            return def;
        }
        Object val = map.get(key);
        if (val instanceof Number n) {
            return n.intValue();
        }
        if (val instanceof String s) {
            try {
                return Integer.parseInt(s.trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    public static float getFloat(Map<String, Object> map, String key, float def) {
        if (map == null || key == null || !map.containsKey(key) || map.get(key) == null) {
            return def;
        }
        Object val = map.get(key);
        if (val instanceof Number n) {
            return n.floatValue();
        }
        if (val instanceof String s) {
            try {
                return Float.parseFloat(s.trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    public static double getDouble(Map<String, Object> map, String key, double def) {
        if (map == null || key == null || !map.containsKey(key) || map.get(key) == null) {
            return def;
        }
        Object val = map.get(key);
        if (val instanceof Number n) {
            return n.doubleValue();
        }
        if (val instanceof String s) {
            try {
                return Double.parseDouble(s.trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    public static long getLong(Map<String, Object> map, String key, long def) {
        if (map == null || key == null || !map.containsKey(key) || map.get(key) == null) {
            return def;
        }
        Object val = map.get(key);
        if (val instanceof Number n) {
            return n.longValue();
        }
        if (val instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
                return def;
            }
        }
        return def;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> getObjectList(Map<String, Object> map, String key) {
        if (map == null || key == null) {
            return Collections.emptyList();
        }
        Object val = map.get(key);
        if (!(val instanceof List<?> rawList)) {
            return Collections.emptyList();
        }
        List<Map<String, Object>> out = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            if (item instanceof Map<?, ?> m) {
                out.add((Map<String, Object>) m);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> getObjectMap(Map<String, Object> map, String key) {
        if (map == null || key == null) {
            return Collections.emptyMap();
        }
        Object val = map.get(key);
        if (val instanceof Map<?, ?> rawMap) {
            return (Map<String, Object>) rawMap;
        }
        return Collections.emptyMap();
    }

    public static String toJson(Object value) {
        StringBuilder sb = new StringBuilder();
        appendJson(sb, value);
        return sb.toString();
    }

    public static void appendJson(StringBuilder sb, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof Boolean || value instanceof Number) {
            sb.append(value);
        } else if (value instanceof Map<?, ?> map) {
            sb.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                sb.append('"').append(escape(String.valueOf(entry.getKey()))).append("\":");
                appendJson(sb, entry.getValue());
            }
            sb.append('}');
        } else if (value instanceof Iterable<?> iterable) {
            sb.append('[');
            boolean first = true;
            for (Object item : iterable) {
                if (!first) sb.append(',');
                first = false;
                appendJson(sb, item);
            }
            sb.append(']');
        } else {
            sb.append('"').append(escape(String.valueOf(value))).append('"');
        }
    }

    public static List<String> getStringList(Map<String, Object> map, String key) {
        if (map == null || key == null) {
            return Collections.emptyList();
        }
        Object val = map.get(key);
        if (!(val instanceof List<?> rawList)) {
            return Collections.emptyList();
        }
        List<String> result = new ArrayList<>(rawList.size());
        for (Object item : rawList) {
            if (item != null) {
                result.add(String.valueOf(item));
            }
        }
        return result;
    }

    public static Map<String, String> getStringMap(Map<String, Object> map, String key) {
        if (map == null || key == null) {
            return Collections.emptyMap();
        }
        Object val = map.get(key);
        if (!(val instanceof Map<?, ?> rawMap)) {
            return Collections.emptyMap();
        }
        Map<String, String> result = new LinkedHashMap<>();
        for (Map.Entry<?, ?> entry : rawMap.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null) {
                result.put(String.valueOf(entry.getKey()), String.valueOf(entry.getValue()));
            }
        }
        return result;
    }

    public static String escape(String s) {
        if (s == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default -> {
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        return sb.toString();
    }

    private Object readValue(int depth) {
        if (depth > 64) {
            throw new IllegalArgumentException("JSON nesting too deep");
        }
        skipWhitespace();
        if (pos >= src.length()) {
            throw new IllegalArgumentException("Unexpected end of JSON at index " + pos);
        }
        char ch = src.charAt(pos);
        return switch (ch) {
            case '{' -> readObject(depth + 1);
            case '[' -> readArray(depth + 1);
            case '"' -> readString();
            case 't', 'f' -> readBoolean();
            case 'n' -> readNull();
            default -> {
                if (ch == '-' || (ch >= '0' && ch <= '9')) {
                    yield readNumber();
                }
                throw new IllegalArgumentException("Unexpected JSON character '" + ch + "' at index " + pos);
            }
        };
    }

    private Map<String, Object> readObject(int depth) {
        expect('{');
        Map<String, Object> map = new LinkedHashMap<>();
        skipWhitespace();
        if (peek('}')) {
            pos++;
            return map;
        }
        while (true) {
            skipWhitespace();
            if (!peek('"')) {
                throw new IllegalArgumentException("Expected string key at index " + pos);
            }
            String key = readString();
            skipWhitespace();
            expect(':');
            Object val = readValue(depth);
            map.put(key, val);
            skipWhitespace();
            if (peek(',')) {
                pos++;
            } else if (peek('}')) {
                pos++;
                break;
            } else {
                throw new IllegalArgumentException("Expected ',' or '}' in object at index " + pos);
            }
        }
        return map;
    }

    private List<Object> readArray(int depth) {
        expect('[');
        List<Object> list = new ArrayList<>();
        skipWhitespace();
        if (peek(']')) {
            pos++;
            return list;
        }
        while (true) {
            Object val = readValue(depth);
            list.add(val);
            skipWhitespace();
            if (peek(',')) {
                pos++;
            } else if (peek(']')) {
                pos++;
                break;
            } else {
                throw new IllegalArgumentException("Expected ',' or ']' in array at index " + pos);
            }
        }
        return list;
    }

    private String readString() {
        expect('"');
        StringBuilder sb = new StringBuilder();
        while (pos < src.length()) {
            char c = src.charAt(pos++);
            if (c == '"') {
                return sb.toString();
            }
            if (c == '\\') {
                if (pos >= src.length()) {
                    throw new IllegalArgumentException("Unterminated escape sequence");
                }
                char esc = src.charAt(pos++);
                switch (esc) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (pos + 4 > src.length()) {
                            throw new IllegalArgumentException("Invalid unicode escape");
                        }
                        String hex = src.substring(pos, pos + 4);
                        try {
                            sb.append((char) Integer.parseInt(hex, 16));
                        } catch (NumberFormatException e) {
                            throw new IllegalArgumentException("Invalid unicode escape: " + hex);
                        }
                        pos += 4;
                    }
                    default -> throw new IllegalArgumentException("Invalid escape character '\\" + esc + "'");
                }
            } else if (c < 0x20) {
                throw new IllegalArgumentException("Unescaped control character in JSON string");
            } else {
                sb.append(c);
            }
        }
        throw new IllegalArgumentException("Unterminated JSON string");
    }

    private Boolean readBoolean() {
        if (src.startsWith("true", pos)) {
            pos += 4;
            return Boolean.TRUE;
        }
        if (src.startsWith("false", pos)) {
            pos += 5;
            return Boolean.FALSE;
        }
        throw new IllegalArgumentException("Invalid boolean literal at index " + pos);
    }

    private Object readNull() {
        if (src.startsWith("null", pos)) {
            pos += 4;
            return null;
        }
        throw new IllegalArgumentException("Invalid null literal at index " + pos);
    }

    private Number readNumber() {
        int start = pos;
        if (src.charAt(pos) == '-') {
            pos++;
        }
        if (pos >= src.length() || !Character.isDigit(src.charAt(pos))) {
            throw new IllegalArgumentException("Invalid number at index " + start);
        }
        while (pos < src.length() && Character.isDigit(src.charAt(pos))) {
            pos++;
        }
        boolean isFloat = false;
        if (pos < src.length() && src.charAt(pos) == '.') {
            isFloat = true;
            pos++;
            if (pos >= src.length() || !Character.isDigit(src.charAt(pos))) {
                throw new IllegalArgumentException("Invalid fractional number at index " + start);
            }
            while (pos < src.length() && Character.isDigit(src.charAt(pos))) {
                pos++;
            }
        }
        if (pos < src.length() && (src.charAt(pos) == 'e' || src.charAt(pos) == 'E')) {
            isFloat = true;
            pos++;
            if (pos < src.length() && (src.charAt(pos) == '+' || src.charAt(pos) == '-')) {
                pos++;
            }
            if (pos >= src.length() || !Character.isDigit(src.charAt(pos))) {
                throw new IllegalArgumentException("Invalid exponent in number at index " + start);
            }
            while (pos < src.length() && Character.isDigit(src.charAt(pos))) {
                pos++;
            }
        }
        String raw = src.substring(start, pos);
        if (!isFloat) {
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException ignored) {
                return Double.parseDouble(raw);
            }
        }
        return Double.parseDouble(raw);
    }

    private void skipWhitespace() {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                pos++;
            } else {
                break;
            }
        }
    }

    private void expect(char expected) {
        if (pos >= src.length() || src.charAt(pos) != expected) {
            throw new IllegalArgumentException("Expected '" + expected + "' at index " + pos);
        }
        pos++;
    }

    private boolean peek(char expected) {
        return pos < src.length() && src.charAt(pos) == expected;
    }
}
