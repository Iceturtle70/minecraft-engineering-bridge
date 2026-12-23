package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.Position3D;

import java.util.List;
import java.util.Map;

public record BlockInspectionSummary(
    Position3D position,
    String blockId,
    String namespace,
    Map<String, String> properties,
    boolean solid,
    boolean transparent,
    boolean air,
    boolean liquid,
    boolean replaceable,
    boolean flammable,
    boolean requiresTool,
    float hardness,
    int lightLevel,
    int blockLight,
    int skyLight,
    List<BoundingBoxSummary> collisionBoxes,
    List<BoundingBoxSummary> outlineBoxes,
    FluidStateSummary fluidState,
    String blockEntityType,
    boolean harvestableWithCurrentTool,
    String effectiveTool,
    ChunkLocationSummary chunkLocation,
    PerceptionMetadata metadata
) {
    public static BlockInspectionSummary notLoaded(int x, int y, int z, String dimension) {
        int cx = x >> 4;
        int cz = z >> 4;
        return new BlockInspectionSummary(
            new Position3D(x, y, z),
            "minecraft:void_air",
            "minecraft",
            Map.of(),
            false,
            true,
            true,
            false,
            false,
            false,
            false,
            0.0f,
            0,
            0,
            0,
            List.of(),
            List.of(),
            FluidStateSummary.ofEmpty(),
            null,
            false,
            null,
            new ChunkLocationSummary(cx, cz, false),
            PerceptionMetadata.notLoaded(dimension, "Chunk [" + cx + ", " + cz + "] is not loaded")
        );
    }
}
