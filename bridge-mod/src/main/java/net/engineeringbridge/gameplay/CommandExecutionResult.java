package net.engineeringbridge.gameplay;

import java.util.List;

public record CommandExecutionResult(
    int index,
    String command,
    boolean success,
    int resultValue,
    List<String> feedback
) {}
