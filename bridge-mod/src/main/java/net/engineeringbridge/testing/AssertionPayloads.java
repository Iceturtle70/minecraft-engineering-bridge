package net.engineeringbridge.testing;

import net.engineeringbridge.world.perception.PerceptionMetadata;

public class AssertionPayloads {

    public record AssertionRequest(
        String assertionType, // STATE, TEMPORAL, EVENT, DELTA, COOLDOWN, INVENTORY, BLOCKSTATE
        String target,
        String expectedValue,
        String comparisonOp, // EQUALS, NOT_EQUALS, GREATER_THAN, LESS_THAN, CONTAINS
        Double tolerance,
        Long timeoutTicks
    ) {}

    public record AssertionResult(
        String assertionType,
        String target,
        boolean passed,
        String actualValue,
        String expectedValue,
        String comparisonOp,
        String message,
        long evaluatedTick,
        PerceptionMetadata metadata
    ) {}
}
