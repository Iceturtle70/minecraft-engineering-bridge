package net.engineeringbridge.gameplay;

import java.util.List;

public record CommandBatchResult(
    boolean success,
    int total,
    int succeeded,
    int failed,
    boolean stoppedEarly,
    long durationMs,
    List<CommandExecutionResult> results,
    String error
) {
    public static CommandBatchResult failed(String error) {
        return new CommandBatchResult(false, 0, 0, 0, false, 0L, List.of(), error);
    }
}
