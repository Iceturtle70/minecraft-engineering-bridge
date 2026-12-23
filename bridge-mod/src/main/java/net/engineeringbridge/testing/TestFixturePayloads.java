package net.engineeringbridge.testing;

import net.engineeringbridge.world.perception.PerceptionMetadata;
import net.engineeringbridge.gameplay.Position3D;
import java.util.List;
import java.util.Map;

public class TestFixturePayloads {

    public record FixtureBlockSpec(
        int x, int y, int z,
        String blockId,
        Map<String, String> properties
    ) {}

    public record FixtureItemSpec(
        int slot,
        String itemId,
        int count,
        Map<String, String> components
    ) {}

    public record FixtureEntitySpec(
        String entityType,
        double x, double y, double z,
        String nbtOrCustomName
    ) {}

    public record TestFixtureSetupRequest(
        String fixtureId,
        Double playerHealth,
        Integer playerHunger,
        Boolean clearInventory,
        List<FixtureItemSpec> items,
        Map<String, String> equipment, // "main_hand", "off_hand", etc.
        List<FixtureBlockSpec> blocks,
        List<FixtureEntitySpec> entities
    ) {}

    public record TestFixtureResult(
        String fixtureId,
        boolean applied,
        String message,
        List<String> spawnedEntityUuids,
        List<Position3D> modifiedBlockPositions,
        PerceptionMetadata metadata
    ) {}

    public record TestFixtureCleanupRequest(
        String fixtureId,
        boolean removeBlocks,
        boolean removeEntities,
        boolean resetPlayer
    ) {}
}
