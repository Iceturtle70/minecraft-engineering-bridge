package net.engineeringbridge.testing;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import net.engineeringbridge.gameplay.Position3D;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class TestHarnessController {
    private final ConcurrentHashMap<String, ActiveFixtureState> activeFixtures = new ConcurrentHashMap<>();

    public record ActiveFixtureState(
        String fixtureId,
        long setupTimestamp,
        List<Position3D> blocksPlaced,
        List<String> spawnedEntities
    ) {}

    public void recordActiveFixture(String fixtureId, List<Position3D> blocks, List<String> entities) {
        activeFixtures.put(fixtureId, new ActiveFixtureState(
            fixtureId,
            System.currentTimeMillis(),
            blocks != null ? List.copyOf(blocks) : List.of(),
            entities != null ? List.copyOf(entities) : List.of()
        ));
    }

    public ActiveFixtureState getActiveFixture(String fixtureId) {
        return activeFixtures.get(fixtureId);
    }

    public ActiveFixtureState removeActiveFixture(String fixtureId) {
        return activeFixtures.remove(fixtureId);
    }

    public AssertionPayloads.AssertionResult evaluateAssertion(
        AssertionPayloads.AssertionRequest req,
        String actualValue,
        long currentTick,
        String dimension
    ) {
        String type = req.assertionType() != null ? req.assertionType().toUpperCase() : "STATE";
        String target = req.target() != null ? req.target() : "unknown";
        String expected = req.expectedValue() != null ? req.expectedValue() : "";
        String actual = actualValue != null ? actualValue : "";
        String op = req.comparisonOp() != null ? req.comparisonOp().toUpperCase() : "EQUALS";

        boolean passed = false;
        String msg = "";

        switch (op) {
            case "EQUALS" -> {
                passed = Objects.equals(actual.trim(), expected.trim());
                msg = passed ? "Values equal" : "Expected '" + expected + "' but got '" + actual + "'";
            }
            case "NOT_EQUALS" -> {
                passed = !Objects.equals(actual.trim(), expected.trim());
                msg = passed ? "Values differ" : "Expected value NOT to equal '" + expected + "'";
            }
            case "CONTAINS" -> {
                passed = actual.toLowerCase().contains(expected.toLowerCase());
                msg = passed ? "Value contains substring" : "'" + actual + "' does not contain '" + expected + "'";
            }
            case "GREATER_THAN" -> {
                try {
                    double actNum = Double.parseDouble(actual);
                    double expNum = Double.parseDouble(expected);
                    passed = actNum > expNum;
                    msg = passed ? "Greater than verified" : actual + " is not > " + expected;
                } catch (NumberFormatException e) {
                    passed = false;
                    msg = "Numeric parse failure for GREATER_THAN: " + e.getMessage();
                }
            }
            case "LESS_THAN" -> {
                try {
                    double actNum = Double.parseDouble(actual);
                    double expNum = Double.parseDouble(expected);
                    passed = actNum < expNum;
                    msg = passed ? "Less than verified" : actual + " is not < " + expected;
                } catch (NumberFormatException e) {
                    passed = false;
                    msg = "Numeric parse failure for LESS_THAN: " + e.getMessage();
                }
            }
            default -> {
                passed = Objects.equals(actual, expected);
                msg = "Default equality check";
            }
        }

        return new AssertionPayloads.AssertionResult(
            type,
            target,
            passed,
            actual,
            expected,
            op,
            msg,
            currentTick,
            PerceptionMetadata.verified(dimension != null ? dimension : "minecraft:overworld", "ASSERTION_ENGINE")
        );
    }
}
