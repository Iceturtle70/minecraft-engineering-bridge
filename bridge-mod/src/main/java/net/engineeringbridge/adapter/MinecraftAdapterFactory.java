package net.engineeringbridge.adapter;

import java.util.logging.Logger;

public class MinecraftAdapterFactory {
    private static final Logger LOGGER = Logger.getLogger("MinecraftAdapterFactory");
    private static MinecraftAdapter activeAdapter;

    public static synchronized MinecraftAdapter getAdapter() {
        if (activeAdapter != null) {
            return activeAdapter;
        }

        try {
            Class<?> flClass = Class.forName("net.fabricmc.loader.api.FabricLoader");
            Object fl = flClass.getMethod("getInstance").invoke(null);
            if (fl != null) {
                boolean hasMc = (boolean) flClass.getMethod("isModLoaded", String.class).invoke(fl, "minecraft");
                if (hasMc) {
                    LOGGER.info("[Bridge] FabricLoader active in Minecraft environment. Activating LiveMinecraftAdapter.");
                    activeAdapter = new LiveMinecraftAdapter();
                    return activeAdapter;
                }
            }
        } catch (Throwable t) {
            LOGGER.info("[Bridge] Outside Fabric client runtime (" + t.getMessage() + "). Using MockMinecraftAdapter.");
        }

        LOGGER.info("[Bridge] Activating MockMinecraftAdapter for headless execution.");
        activeAdapter = new MockMinecraftAdapter();
        return activeAdapter;
    }

    public static synchronized void setAdapter(MinecraftAdapter adapter) {
        activeAdapter = adapter;
    }
}
