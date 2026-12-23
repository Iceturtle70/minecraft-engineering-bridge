package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.ItemStackSummary;
import net.engineeringbridge.gameplay.Position3D;
import net.engineeringbridge.gameplay.Rotation2D;
import net.engineeringbridge.gameplay.StatusEffectSummary;

import java.util.List;
import java.util.Map;

public record EntityInspectionSummary(
    String uuid,
    String entityType,
    String category,    // MONSTER, CREATURE, AMBIENT, WATER_CREATURE, PLAYER, ITEM, PROJECTILE, VEHICLE, OTHER
    String customName,
    Position3D position,
    Position3D velocity,
    Rotation2D rotation,
    float headYaw,
    BoundingBoxSummary boundingBox,
    float width,
    float height,
    boolean onGround,
    boolean inWater,
    boolean inLava,
    boolean glowing,
    boolean invisible,
    boolean isSneaking,
    boolean isSprinting,
    boolean isAlive,
    Float health,
    Float maxHealth,
    Float absorption,
    Integer air,
    List<StatusEffectSummary> activeEffects,
    ItemStackSummary mainHand,
    ItemStackSummary offHand,
    ItemStackSummary headArmor,
    ItemStackSummary chestArmor,
    ItemStackSummary legsArmor,
    ItemStackSummary feetArmor,
    ItemStackSummary droppedItem, // Only present if entityType is minecraft:item
    double distanceToPlayer,
    boolean lineOfSightToPlayer,
    boolean reachableByPlayer,
    Map<String, String> extraAttributes,
    PerceptionMetadata metadata
) {}
