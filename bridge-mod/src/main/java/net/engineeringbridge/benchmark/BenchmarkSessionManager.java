package net.engineeringbridge.benchmark;

import net.engineeringbridge.telemetry.FrametimeRingBuffer;

import java.util.concurrent.atomic.AtomicReference;

public class BenchmarkSessionManager {
    public enum Phase {
        IDLE,
        WARMUP,
        RECORDING
    }

    public record SessionState(
        Phase phase,
        String testId,
        long startEpochMs,
        long startMonoNs,
        long endMonoNs,
        int framesRecorded
    ) {}

    private final AtomicReference<Phase> currentPhase = new AtomicReference<>(Phase.IDLE);
    private volatile String activeTestId = null;
    private volatile long startEpochMs = 0;
    private volatile long startMonoNs = 0;
    private volatile long endMonoNs = 0;
    private volatile int framesRecorded = 0;

    public synchronized void startWarmup(String testId) {
        this.activeTestId = testId;
        this.currentPhase.set(Phase.WARMUP);
        this.startEpochMs = System.currentTimeMillis();
        this.startMonoNs = System.nanoTime();
        this.endMonoNs = 0;
        this.framesRecorded = 0;
    }

    public synchronized void startRecording() {
        this.currentPhase.set(Phase.RECORDING);
        this.startEpochMs = System.currentTimeMillis();
        this.startMonoNs = System.nanoTime();
        this.endMonoNs = 0;
        this.framesRecorded = 0;
    }

    public synchronized void stopRecording(int finalFrameCount) {
        this.currentPhase.set(Phase.IDLE);
        this.endMonoNs = System.nanoTime();
        this.framesRecorded = finalFrameCount;
    }

    public synchronized void reset() {
        this.currentPhase.set(Phase.IDLE);
        this.activeTestId = null;
        this.startEpochMs = 0;
        this.startMonoNs = 0;
        this.endMonoNs = 0;
        this.framesRecorded = 0;
    }

    public SessionState getState() {
        return new SessionState(
            currentPhase.get(),
            activeTestId,
            startEpochMs,
            startMonoNs,
            endMonoNs,
            framesRecorded
        );
    }

    public Phase getPhase() {
        return currentPhase.get();
    }

    public boolean isRunning() {
        return currentPhase.get() != Phase.IDLE;
    }
}
