package net.engineeringbridge.gameplay;

import java.util.Collections;
import java.util.List;

public record PlayerStateSummary(
    boolean inGame,
    String playerName,
    String uuid,
    float health,
    float maxHealth,
    int foodLevel,
    float saturation,
    Position3D position,
    Rotation2D rotation,
    Position3D velocity,
    MovementStates states,
    List<StatusEffectSummary> activeEffects,
    InventorySummary inventory,
    List<String> activeCooldowns,
    String currentScreen,
    String worldName,
    String dimension,
    boolean isPaused
) {
    public static PlayerStateSummary notInGame() {
        return new PlayerStateSummary(
            false,
            null,
            null,
            0f,
            0f,
            0,
            0f,
            new Position3D(0, 0, 0),
            new Rotation2D(0, 0),
            new Position3D(0, 0, 0),
            new MovementStates(false, false, false, false, false, false),
            Collections.emptyList(),
            new InventorySummary(0, ItemStackSummary.empty(), ItemStackSummary.empty(), Collections.emptyMap(), Collections.emptyList(), Collections.emptyList()),
            Collections.emptyList(),
            null,
            null,
            null,
            false
        );
    }
}
