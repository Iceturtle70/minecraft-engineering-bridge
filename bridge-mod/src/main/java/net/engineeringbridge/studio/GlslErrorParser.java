package net.engineeringbridge.studio;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-JDK GLSL and Iris shader compiler error parser supporting NVIDIA, Mesa/AMD/Intel, and file-prefixed formats.
 */
public final class GlslErrorParser {
    private static final Pattern FILE_LINE_MSG = Pattern.compile(
        "([A-Za-z0-9_./\\\\-]+\\.(?:vsh|fsh|gsh|csh|glsl|tcs|tes)):(\\d+)(?::\\d+)?\\s*[:\\-]\\s*(.+)"
    );
    private static final Pattern NVIDIA_ERR = Pattern.compile(
        "^\\s*\\d+\\((\\d+)\\)\\s*:\\s*(error|warning)\\s*([^:]*):?\\s*(.+)$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern MESA_ERR = Pattern.compile(
        "^\\s*(?:ERROR|WARNING):\\s*\\d+:(\\d+):\\s*(.+)$",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern IRIS_COMPILE_FILE = Pattern.compile(
        "(?:in|at|compiling|linking)\\s+(?:(?:vertex|fragment|geometry|compute|tess(?:ellation)?)\\s+)?(?:shader\\s+)?(/?[A-Za-z0-9_./\\\\-]+\\.(?:vsh|fsh|gsh|csh|glsl|tcs|tes))",
        Pattern.CASE_INSENSITIVE
    );

    private GlslErrorParser() {}

    public static List<StudioPayloads.ShaderErrorDetail> parse(Iterable<String> messages) {
        if (messages == null) {
            return List.of();
        }
        List<StudioPayloads.ShaderErrorDetail> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        String currentFileHint = "";

        for (String block : messages) {
            if (block == null || block.isBlank()) {
                continue;
            }
            for (String rawLine : block.split("\\R")) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    continue;
                }
                Matcher fileHintMatcher = IRIS_COMPILE_FILE.matcher(line);
                if (fileHintMatcher.find()) {
                    currentFileHint = fileHintMatcher.group(1);
                }

                Matcher m1 = FILE_LINE_MSG.matcher(line);
                if (m1.find()) {
                    String f = m1.group(1);
                    int ln = parseIntSafe(m1.group(2));
                    String msg = m1.group(3).trim();
                    currentFileHint = f;
                    addUnique(out, seen, f, ln, inferStage(f, line), msg);
                    continue;
                }

                Matcher m2 = NVIDIA_ERR.matcher(line);
                if (m2.matches()) {
                    int ln = parseIntSafe(m2.group(1));
                    String kind = m2.group(2).toUpperCase(Locale.ROOT);
                    String code = m2.group(3).trim();
                    String msg = (code.isEmpty() ? "" : "[" + code + "] ") + m2.group(4).trim();
                    String f = currentFileHint.isEmpty() ? "unknown" : currentFileHint;
                    addUnique(out, seen, f, ln, inferStage(f, kind + " " + line), msg);
                    continue;
                }

                Matcher m3 = MESA_ERR.matcher(line);
                if (m3.matches()) {
                    int ln = parseIntSafe(m3.group(1));
                    String msg = m3.group(2).trim();
                    String f = currentFileHint.isEmpty() ? "unknown" : currentFileHint;
                    addUnique(out, seen, f, ln, inferStage(f, line), msg);
                    continue;
                }

                String lower = line.toLowerCase(Locale.ROOT);
                if ((lower.contains("shadercompileexception") || lower.contains("failed to compile")
                    || lower.contains("failed to link") || lower.contains("glsl") || lower.contains("syntax error"))
                    && !line.startsWith("at ")) {
                    String f = currentFileHint.isEmpty() ? "pipeline" : currentFileHint;
                    addUnique(out, seen, f, 0, inferStage(f, line), truncate(line, 300));
                }
            }
        }
        return out;
    }

    private static void addUnique(
        List<StudioPayloads.ShaderErrorDetail> out,
        Set<String> seen,
        String file,
        int line,
        String stage,
        String message
    ) {
        String key = file + ":" + line + "|" + message;
        if (seen.add(key)) {
            out.add(new StudioPayloads.ShaderErrorDetail(file, line, stage, message));
        }
    }

    private static int parseIntSafe(String s) {
        try {
            return Integer.parseInt(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String inferStage(String file, String context) {
        String lc = (file + " " + context).toLowerCase(Locale.ROOT);
        if (lc.contains(".vsh") || lc.contains("vertex")) return "VERTEX";
        if (lc.contains(".fsh") || lc.contains("fragment")) return "FRAGMENT";
        if (lc.contains(".gsh") || lc.contains("geometry")) return "GEOMETRY";
        if (lc.contains(".csh") || lc.contains("compute")) return "COMPUTE";
        if (lc.contains("link")) return "LINK";
        return "COMPILE";
    }

    private static String truncate(String s, int maxLen) {
        return s.length() <= maxLen ? s : s.substring(0, maxLen) + "...";
    }
}
