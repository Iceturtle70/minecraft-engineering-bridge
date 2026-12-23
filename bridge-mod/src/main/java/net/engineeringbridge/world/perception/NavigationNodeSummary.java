package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.Position3D;

public record NavigationNodeSummary(
    Position3D position,
    boolean walkable,
    boolean hazard,
    String hazardType, // LAVA, FIRE, CACTUS, SWEET_BERRY, POWDER_SNOW, FALL, SUFFOCATION, NONE
    boolean solidFloor,
    double clearanceHeight,
    boolean isStair,
    boolean isSlab,
    boolean isLadder,
    boolean isOpenDoor,
    boolean isWater
) {}
