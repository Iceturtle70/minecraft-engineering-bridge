package net.engineeringbridge.world;

import net.engineeringbridge.adapter.MinecraftAdapter;
import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.adapter.MockMinecraftAdapter;

import java.util.List;

public class WorldController {
    private final MinecraftAdapter adapter;

    public WorldController() {
        this(MinecraftAdapterFactory.getAdapter());
    }

    public WorldController(MinecraftAdapter adapter) {
        this.adapter = adapter;
    }

    public List<WorldSummary> listWorlds() {
        return adapter.listWorlds();
    }

    public WorldActionResult joinWorld(String worldName, String serverAddress) {
        if ((worldName == null || worldName.isBlank()) && (serverAddress == null || serverAddress.isBlank())) {
            return WorldActionResult.failed("JOIN", null, "Either 'world_name' or 'server_address' must be specified.");
        }

        if (worldName != null && !worldName.isBlank()) {
            return adapter.joinSingleplayer(worldName);
        } else {
            return adapter.joinMultiplayer(serverAddress);
        }
    }

    public WorldActionResult leaveWorld() {
        return adapter.leaveWorld();
    }

    public boolean isWorldReady() {
        return adapter.isWorldReady();
    }

    public boolean isInWorld() {
        return adapter.inGame();
    }

    public String getCurrentWorldName() {
        return adapter.getWorldName();
    }

    public void addMockWorld(WorldSummary world) {
        if (adapter instanceof MockMinecraftAdapter mock) {
            mock.addMockWorld(world);
        }
    }
}
