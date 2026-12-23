package net.engineeringbridge.profiler;

import jdk.jfr.Configuration;
import jdk.jfr.Recording;
import jdk.jfr.RecordingState;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Map;
import java.util.logging.Logger;

public class JfrController {
    private static final Logger LOGGER = Logger.getLogger("JfrController");

    public record JfrStatus(
        boolean isRecording,
        String recordingName,
        long startEpochMs,
        long elapsedSeconds,
        String dumpPath
    ) {}

    private Recording activeRecording;
    private String activeName;
    private long startEpochMs;
    private String lastDumpPath;
    private final Path dumpDirectory;

    public JfrController(Path dumpDirectory) {
        this.dumpDirectory = dumpDirectory;
        try {
            Files.createDirectories(dumpDirectory);
        } catch (IOException ignored) {}
    }

    public synchronized Map<String, Object> start(String name, String presetName, int maxDurationSeconds) throws Exception {
        if (activeRecording != null && activeRecording.getState() == RecordingState.RUNNING) {
            throw new IllegalStateException("A JFR recording is already running: " + activeName);
        }

        String preset = (presetName == null || presetName.isBlank()) ? "profile" : presetName.toLowerCase();
        Configuration config;
        try {
            config = Configuration.getConfiguration(preset);
        } catch (Exception e) {
            LOGGER.warning("Could not load JFR preset '" + preset + "', falling back to 'default': " + e.getMessage());
            config = Configuration.getConfiguration("default");
        }

        this.activeRecording = new Recording(config);
        this.activeName = (name == null || name.isBlank()) ? "jfr-session-" + System.currentTimeMillis() : name;
        this.activeRecording.setName(activeName);

        if (maxDurationSeconds > 0) {
            this.activeRecording.setDuration(java.time.Duration.ofSeconds(maxDurationSeconds));
        }

        this.activeRecording.start();
        this.startEpochMs = System.currentTimeMillis();
        LOGGER.info("[JFR] Recording started: " + activeName + " (Preset: " + preset + ")");

        return Map.of(
            "success", true,
            "recording_name", activeName,
            "preset", preset,
            "start_epoch_ms", startEpochMs,
            "status", "RUNNING"
        );
    }

    public synchronized Map<String, Object> stop() throws Exception {
        if (activeRecording == null || activeRecording.getState() != RecordingState.RUNNING) {
            throw new IllegalStateException("No active JFR recording to stop.");
        }

        activeRecording.stop();
        long durationMs = System.currentTimeMillis() - startEpochMs;

        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss").format(new Date());
        String filename = activeName.replaceAll("[^a-zA-Z0-9_-]", "_") + "_" + timestamp + ".jfr";
        Path targetPath = dumpDirectory.resolve(filename);

        activeRecording.dump(targetPath);
        activeRecording.close();
        this.lastDumpPath = targetPath.toAbsolutePath().toString();
        this.activeRecording = null;

        long fileSize = Files.size(targetPath);
        LOGGER.info("[JFR] Recording stopped and dumped to: " + lastDumpPath + " (" + fileSize + " bytes)");

        return Map.of(
            "success", true,
            "recording_name", activeName,
            "duration_ms", durationMs,
            "dump_path", lastDumpPath,
            "file_size_bytes", fileSize,
            "status", "STOPPED"
        );
    }

    public synchronized JfrStatus getStatus() {
        boolean running = activeRecording != null && activeRecording.getState() == RecordingState.RUNNING;
        long elapsed = running ? (System.currentTimeMillis() - startEpochMs) / 1000 : 0;
        return new JfrStatus(running, activeName, startEpochMs, elapsed, lastDumpPath);
    }
}
