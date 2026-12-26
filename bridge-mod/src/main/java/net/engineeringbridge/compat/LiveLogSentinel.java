package net.engineeringbridge.compat;

import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.LogRingBuffer;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Attaches to Log4j2 root logger in live Fabric runtime to capture real mod errors and exceptions.
 */
public final class LiveLogSentinel {
    private static final AtomicBoolean INSTALLED = new AtomicBoolean(false);

    private LiveLogSentinel() {}

    public static void install(LogRingBuffer logBuffer) {
        if (!INSTALLED.compareAndSet(false, true)) {
            return;
        }
        try {
            if (!(LogManager.getContext(false) instanceof LoggerContext ctx)) {
                return;
            }
            AbstractAppender appender = new AbstractAppender("BridgeLiveErrorSentinel", null, null, true, Property.EMPTY_ARRAY) {
                @Override
                public void append(LogEvent event) {
                    if (event == null || event.getLevel() == null) {
                        return;
                    }
                    String loggerName = event.getLoggerName() != null ? event.getLoggerName() : "";
                    if ("MinecraftEngineeringBridge".equals(loggerName) || loggerName.startsWith("net.engineeringbridge")) {
                        return;
                    }
                    Level lvl = event.getLevel();
                    Throwable thrown = event.getThrown();
                    String msg = event.getMessage() != null ? event.getMessage().getFormattedMessage() : "";
                    if (msg == null) msg = "";

                    if (lvl.intLevel() <= Level.ERROR.intLevel()) {
                        if (logBuffer != null) {
                            logBuffer.log(lvl.name(), "[" + loggerName + "] " + msg);
                        }
                        String excClass = thrown != null ? thrown.getClass().getName() : "LogError";
                        BridgeRuntimeHooks.recordError(lvl.name(), loggerName, excClass, msg, extractTopFrames(thrown));
                    } else if (lvl.intLevel() <= Level.WARN.intLevel() && (thrown != null || looksCriticalWarning(msg))) {
                        if (logBuffer != null) {
                            logBuffer.log(lvl.name(), "[" + loggerName + "] " + msg);
                        }
                        String excClass = thrown != null ? thrown.getClass().getName() : "Warning";
                        BridgeRuntimeHooks.recordError(lvl.name(), loggerName, excClass, msg, extractTopFrames(thrown));
                    }
                }
            };
            appender.start();
            ctx.getConfiguration().addAppender(appender);
            ctx.getConfiguration().getRootLogger().addAppender(appender, Level.WARN, null);
            ctx.updateLoggers();
        } catch (Throwable ignored) {
            INSTALLED.set(false);
        }
    }

    private static boolean looksCriticalWarning(String msg) {
        String lower = msg.toLowerCase(Locale.ROOT);
        return lower.contains("exception") || lower.contains("mixin") || lower.contains("error") || lower.contains("failed to");
    }

    private static List<String> extractTopFrames(Throwable t) {
        if (t == null) {
            return List.of();
        }
        Throwable root = t;
        int depth = 0;
        while (root.getCause() != null && root.getCause() != root && depth++ < 8) {
            root = root.getCause();
        }
        StackTraceElement[] stack = root.getStackTrace();
        if (stack == null || stack.length == 0) {
            return List.of();
        }
        List<String> frames = new ArrayList<>(5);
        for (StackTraceElement el : stack) {
            String cls = el.getClassName();
            if (cls.startsWith("java.lang.reflect.") || cls.startsWith("jdk.internal.") || cls.startsWith("io.netty.")) {
                continue;
            }
            frames.add(cls + "." + el.getMethodName() + ":" + el.getLineNumber());
            if (frames.size() >= 5) {
                break;
            }
        }
        return frames;
    }
}
