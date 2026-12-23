package net.engineeringbridge.world.perception;

import net.engineeringbridge.gameplay.Position3D;
import net.engineeringbridge.gameplay.Rotation2D;

import java.util.List;

public record PlayerPerceptionSummary(
    Position3D position,
    Position3D eyePosition,
    Position3D cameraPosition,
    Rotation2D rotation,
    Position3D lookVector, // Normalized 3D direction vector (dx, dy, dz)
    double width,
    double height,
    double interactionReach,
    double attackReach,
    boolean onGround,
    boolean inWater,
    boolean inLava,
    boolean isSubmerged,
    boolean isClimbing,
    boolean isGliding,
    boolean isSwimming,
    boolean isFlying,
    boolean hasHorizontalCollision,
    boolean hasVerticalCollision,
    Position3D velocity,
    double horizontalSpeed,
    double verticalSpeed,
    RaycastInspectionSummary crosshairTarget,
    List<Position3D> obstaclesToTarget,
    PerceptionMetadata metadata
) {}
