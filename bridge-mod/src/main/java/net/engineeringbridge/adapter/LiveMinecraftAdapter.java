package net.engineeringbridge.adapter;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.world.level.storage.LevelStorage;
import net.minecraft.world.level.storage.LevelSummary;
import net.engineeringbridge.world.WorldActionResult;
import net.engineeringbridge.world.WorldSummary;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import net.engineeringbridge.adapter.live.*;
import net.engineeringbridge.studio.StudioPayloads;
import net.engineeringbridge.compat.ExternalAccessoriesCompat;
import net.engineeringbridge.compat.FabricTransferCompat;
import net.engineeringbridge.compat.LiveMixinInspector;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.LiveErrorRingBuffer;
import net.engineeringbridge.world.WorldCheckpointSummary;
import net.engineeringbridge.world.WorldRollbackResult;
import net.engineeringbridge.mixin.HandledScreenAccessor;
import net.engineeringbridge.gameplay.*;
import net.engineeringbridge.world.perception.*;
import net.engineeringbridge.diagnostics.*;
import net.engineeringbridge.inspection.*;
import net.engineeringbridge.tracer.*;
import net.engineeringbridge.testing.*;
import net.engineeringbridge.snapshot.*;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.narration.Narration;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.command.ReturnValueConsumer;
import net.minecraft.component.ComponentChanges;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.Monster;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.vehicle.VehicleEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.inventory.Inventory;
import net.minecraft.state.property.Property;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Box;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.LightType;
import net.minecraft.world.RaycastContext;
import net.minecraft.world.World;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.c2s.play.ClientCommandC2SPacket;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import net.minecraft.network.packet.c2s.play.UpdateSelectedSlotC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.server.command.CommandOutput;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.text.OrderedText;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.component.type.NbtComponent;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.logging.Logger;

public class LiveMinecraftAdapter implements MinecraftAdapter {
    private static final Logger LOGGER = Logger.getLogger("LiveMinecraftAdapter");
    private final LiveCommandDriver commandDriver = new LiveCommandDriver();
    private final LiveGuiDriver guiDriver = new LiveGuiDriver();
    private final LiveScreenshotDriver screenshotDriver = new LiveScreenshotDriver(guiDriver);
    private final LiveWorldCheckpointDriver checkpointDriver = new LiveWorldCheckpointDriver();
    private final LiveShaderDriver shaderDriver = new LiveShaderDriver();
    private final LivePackDriver packDriver = new LivePackDriver();

    @Override
    public boolean isLive() {
        return true;
    }

    @Override
    public String getMinecraftVersion() {
        try {
            return SharedConstants.getGameVersion().getName();
        } catch (Exception e) {
            return "1.21.1";
        }
    }

    @Override
    public boolean inGame() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null && client.world != null && client.player != null;
    }

    @Override
    public String getWorldName() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) return null;
        if (client.getServer() != null) {
            try {
                java.nio.file.Path rootPath = client.getServer()
                    .getSavePath(net.minecraft.util.WorldSavePath.ROOT)
                    .toAbsolutePath()
                    .normalize();
                try {
                    rootPath = rootPath.toRealPath();
                } catch (Exception ignored) {}
                java.nio.file.Path folder = rootPath.getFileName();
                if (folder != null) {
                    String folderName = folder.toString();
                    if (!folderName.isBlank() && !".".equals(folderName)) {
                        return folderName;
                    }
                }
            } catch (Exception ignored) {}
            return client.getServer().getSaveProperties().getLevelName();
        }
        if (client.getCurrentServerEntry() != null) {
            return client.getCurrentServerEntry().address;
        }
        return null;
    }

    @Override
    public String getDimension() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) return null;
        return client.world.getRegistryKey().getValue().toString();
    }

    @Override
    public boolean isPaused() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null && client.isPaused();
    }

    @Override
    public String getCurrentScreen() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.currentScreen == null) return null;
        return client.currentScreen.getClass().getSimpleName();
    }

    @Override
    public int getCurrentFps() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null ? client.getCurrentFps() : 0;
    }

    @Override
    public int getWindowWidth() {
        MinecraftClient client = MinecraftClient.getInstance();
        return (client != null && client.getWindow() != null) ? client.getWindow().getWidth() : 1920;
    }

    @Override
    public int getWindowHeight() {
        MinecraftClient client = MinecraftClient.getInstance();
        return (client != null && client.getWindow() != null) ? client.getWindow().getHeight() : 1080;
    }

    @Override
    public int getRenderDistance() {
        MinecraftClient client = MinecraftClient.getInstance();
        return (client != null && client.options != null) ? client.options.getViewDistance().getValue() : 12;
    }

    @Override
    public int getSimulationDistance() {
        MinecraftClient client = MinecraftClient.getInstance();
        return (client != null && client.options != null) ? client.options.getSimulationDistance().getValue() : 12;
    }

    @Override
    public boolean isVsync() {
        MinecraftClient client = MinecraftClient.getInstance();
        return (client != null && client.options != null) && client.options.getEnableVsync().getValue();
    }

    @Override
    public int getMaxFps() {
        MinecraftClient client = MinecraftClient.getInstance();
        return (client != null && client.options != null) ? client.options.getMaxFps().getValue() : 190;
    }

    @Override
    public String getGraphicsMode() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            return client.options.getGraphicsMode().getValue().toString();
        }
        return "FANCY";
    }

    @Override
    public void setRenderDistance(int rd) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            client.execute(() -> {
                client.options.getViewDistance().setValue(rd);
                client.options.write();
            });
        }
    }

    @Override
    public void setSimulationDistance(int sd) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            client.execute(() -> {
                client.options.getSimulationDistance().setValue(sd);
                client.options.write();
            });
        }
    }

    @Override
    public void setVsync(boolean vsync) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            client.execute(() -> {
                client.options.getEnableVsync().setValue(vsync);
                client.options.write();
            });
        }
    }

    @Override
    public void setMaxFps(int maxFps) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && client.options != null) {
            client.execute(() -> {
                client.options.getMaxFps().setValue(maxFps);
                client.options.write();
            });
        }
    }

    @Override
    public Boolean isShadersInstalled() {
        return FabricLoader.getInstance().isModLoaded("iris");
    }

    @Override
    public Boolean isShadersActive() {
        if (!isShadersInstalled()) return false;
        try {
            Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            Object inst = apiClass.getMethod("getInstance").invoke(null);
            Object config = apiClass.getMethod("getConfig").invoke(inst);
            return (boolean) config.getClass().getMethod("areShadersEnabled").invoke(config);
        } catch (Exception e) {
            try {
                Class<?> irisClass = Class.forName("net.irisshaders.iris.Iris");
                Object cfg = irisClass.getMethod("getIrisConfig").invoke(null);
                return (boolean) cfg.getClass().getMethod("areShadersEnabled").invoke(cfg);
            } catch (Exception ignored) {
                return false;
            }
        }
    }

    @Override
    public String getCurrentShaderPack() {
        if (!isShadersInstalled()) return null;
        try {
            Class<?> irisClass = Class.forName("net.irisshaders.iris.Iris");
            Object name = irisClass.getMethod("getCurrentPackName").invoke(null);
            if (name != null && !name.toString().isBlank()) {
                return name.toString();
            }
            Object cfg = irisClass.getMethod("getIrisConfig").invoke(null);
            java.util.Optional<?> opt = (java.util.Optional<?>) cfg.getClass().getMethod("getShaderPackName").invoke(cfg);
            return (opt != null && opt.isPresent()) ? opt.get().toString() : null;
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public List<String> getAvailableShaderPacks() {
        return shaderDriver.scanAvailablePacks();
    }

    @Override
    public void setShadersActive(boolean active) {
        if (!isShadersInstalled()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            LOGGER.warning("[Iris] Cannot set shader state: MinecraftClient instance is null");
            return;
        }

        LOGGER.info("[Iris] Scheduling shader toggle (active=" + active + ") on Minecraft render thread.");
        client.execute(() -> {
            try {
                try {
                    Class<?> apiClass = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    Object inst = apiClass.getMethod("getInstance").invoke(null);
                    Object config = apiClass.getMethod("getConfig").invoke(inst);
                    config.getClass().getMethod("setShadersEnabledAndApply", boolean.class).invoke(config, active);
                    LOGGER.info("[Iris] Shader state toggled and reloaded via IrisApi: " + active);
                    return;
                } catch (Exception ex) {
                    LOGGER.fine("[Iris] Falling back to direct Iris.reload(): " + ex.getMessage());
                }

                Class<?> irisClass = Class.forName("net.irisshaders.iris.Iris");
                Object cfg = irisClass.getMethod("getIrisConfig").invoke(null);
                cfg.getClass().getMethod("setShadersEnabled", boolean.class).invoke(cfg, active);
                cfg.getClass().getMethod("save").invoke(cfg);
                irisClass.getMethod("reload").invoke(null);
                LOGGER.info("[Iris] Shader state toggled and reloaded via Iris config: " + active);
            } catch (Exception e) {
                LOGGER.severe("[Iris] Failed to toggle shader state on render thread: " + e.getMessage());
            }
        });
    }

    @Override
    public void setShaderPack(String packName) {
        if (!isShadersInstalled()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            LOGGER.warning("[Iris] Cannot set shader pack: MinecraftClient instance is null");
            return;
        }

        LOGGER.info("[Iris] Scheduling shader pack update ('" + packName + "') on Minecraft render thread.");
        client.execute(() -> {
            try {
                Class<?> irisClass = Class.forName("net.irisshaders.iris.Iris");
                Object cfg = irisClass.getMethod("getIrisConfig").invoke(null);

                if (packName == null || packName.isBlank() || packName.equalsIgnoreCase("OFF") || packName.equalsIgnoreCase("NONE")) {
                    cfg.getClass().getMethod("setShadersEnabled", boolean.class).invoke(cfg, false);
                    cfg.getClass().getMethod("save").invoke(cfg);
                    irisClass.getMethod("reload").invoke(null);
                    LOGGER.info("[Iris] Shader disabled and reloaded on render thread");
                    return;
                }

                // Check available packs to resolve fuzzy names (e.g. without .zip)
                String resolvedPack = packName;
                List<String> available = getAvailableShaderPacks();
                for (String p : available) {
                    if (p.equalsIgnoreCase(packName) || p.equalsIgnoreCase(packName + ".zip")) {
                        resolvedPack = p;
                        break;
                    }
                }

                cfg.getClass().getMethod("setShaderPackName", String.class).invoke(cfg, resolvedPack);
                cfg.getClass().getMethod("setShadersEnabled", boolean.class).invoke(cfg, true);
                cfg.getClass().getMethod("save").invoke(cfg);
                irisClass.getMethod("reload").invoke(null);
                LOGGER.info("[Iris] Shader pack set to '" + resolvedPack + "' and reloaded on render thread");
            } catch (Exception e) {
                LOGGER.severe("[Iris] Failed to set shader pack on render thread: " + e.getMessage());
            }
        });
    }

    @Override
    public Boolean isVoxyInstalled() {
        return FabricLoader.getInstance().isModLoaded("voxy");
    }

    @Override
    public Boolean isVoxyActive() {
        if (!isVoxyInstalled()) return false;
        try {
            Path voxyCfg = FabricLoader.getInstance().getConfigDir().resolve("voxy-config.json");
            if (Files.exists(voxyCfg)) {
                String json = Files.readString(voxyCfg);
                return json.contains("\"enabled\": true") || json.contains("\"enabled\":true");
            }
        } catch (Exception ignored) {}
        return false;
    }

    @Override
    public Double getVoxyDistance() {
        if (!isVoxyInstalled()) return null;
        try {
            Path voxyCfg = FabricLoader.getInstance().getConfigDir().resolve("voxy-config.json");
            if (Files.exists(voxyCfg)) {
                String json = Files.readString(voxyCfg);
                if (json.contains("\"section_render_distance\":")) {
                    int idx = json.indexOf("\"section_render_distance\":") + 26;
                    int end = json.indexOf(",", idx);
                    if (end == -1) end = json.indexOf("}", idx);
                    if (end > idx) {
                        return Double.parseDouble(json.substring(idx, end).trim());
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    @Override
    public void setVoxyDistance(double distance) {
        if (!isVoxyInstalled()) return;
        try {
            Path voxyCfg = FabricLoader.getInstance().getConfigDir().resolve("voxy-config.json");
            if (Files.exists(voxyCfg)) {
                String json = Files.readString(voxyCfg);
                String pattern = "\"section_render_distance\":";
                int idx = json.indexOf(pattern);
                if (idx != -1) {
                    int end = json.indexOf(",", idx);
                    if (end == -1) end = json.indexOf("}", idx);
                    String updated = json.substring(0, idx + pattern.length()) + " " + distance + json.substring(end);
                    Files.writeString(voxyCfg, updated);
                }
            }
        } catch (Exception e) {
            LOGGER.warning("[Voxy] Could not update distance: " + e.getMessage());
        }
    }

    @Override
    public List<WorldSummary> listWorlds() {
        List<WorldSummary> result = new ArrayList<>();
        try {
            Path gameDir = FabricLoader.getInstance() != null ? FabricLoader.getInstance().getGameDir() : Path.of(".");
            Path savesDir = gameDir.resolve("saves");
            if (Files.isDirectory(savesDir)) {
                try (var stream = Files.list(savesDir)) {
                    for (Path p : stream.toList()) {
                        if (Files.isDirectory(p) && Files.exists(p.resolve("level.dat"))) {
                            String folderName = p.getFileName().toString();
                            long lastPlayed = 0L;
                            try {
                                lastPlayed = Files.getLastModifiedTime(p.resolve("level.dat")).toMillis();
                            } catch (Exception ignored) {}
                            result.add(new WorldSummary(
                                folderName,
                                folderName,
                                lastPlayed,
                                "1.21.1",
                                false
                            ));
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warning("[World] Error scanning saves directory: " + e.getMessage());
        }
        return Collections.unmodifiableList(result);
    }

    @Override
    public WorldActionResult joinSingleplayer(String worldName) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return WorldActionResult.failed("JOIN", worldName, "MinecraftClient instance not available.");
        }

        LOGGER.info("[World] Executing live singleplayer load: " + worldName);
        client.execute(() -> {
            try {
                client.createIntegratedServerLoader().start(worldName, () -> {
                    client.setScreen(new TitleScreen());
                });

                // Multi-check auto-confirmation for experimental settings prompt
                for (int i = 1; i <= 12; i++) {
                    CompletableFuture.delayedExecutor(i * 400, TimeUnit.MILLISECONDS).execute(() -> {
                        client.execute(() -> {
                            if (client.currentScreen != null) {
                                String title = client.currentScreen.getTitle().getString().toLowerCase();
                                if (title.contains("experimental") || title.contains("experimentell") || title.contains("backup")) {
                                    LOGGER.info("[World] Auto-confirming experimental world prompt on screen: " + title);
                                    clickGuiButton(1, null);
                                }
                            }
                        });
                    });
                }
            } catch (Exception e) {
                LOGGER.severe("[World] Failed to execute singleplayer load: " + e.getMessage());
            }
        });

        return WorldActionResult.ok("JOIN", worldName, "JOINING_INITIATED");
    }

    @Override
    public WorldActionResult joinMultiplayer(String serverAddress) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return WorldActionResult.failed("JOIN", serverAddress, "MinecraftClient instance not available.");
        }

        LOGGER.info("[World] Executing live multiplayer connect: " + serverAddress);
        client.execute(() -> {
            try {
                ServerAddress addr = ServerAddress.parse(serverAddress);
                ServerInfo info = new ServerInfo("Benchmark Target", serverAddress, ServerInfo.ServerType.OTHER);
                ConnectScreen.connect(client.currentScreen, client, addr, info, false, null);
            } catch (Exception e) {
                LOGGER.severe("[World] Failed to execute multiplayer connect: " + e.getMessage());
            }
        });

        return WorldActionResult.ok("JOIN", serverAddress, "CONNECTING_INITIATED");
    }

    @Override
    public WorldActionResult leaveWorld() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return WorldActionResult.failed("LEAVE", null, "MinecraftClient instance not available.");
        }

        LOGGER.info("[World] Executing live world disconnect.");
        client.execute(() -> {
            try {
                if (client.world != null) {
                    client.world.disconnect();
                    client.disconnect();
                    client.setScreen(new TitleScreen());
                }
            } catch (Exception e) {
                LOGGER.severe("[World] Failed to execute disconnect: " + e.getMessage());
            }
        });

        return WorldActionResult.ok("LEAVE", null, "DISCONNECTING_INITIATED");
    }

    @Override
    public boolean isWorldReady() {
        MinecraftClient client = MinecraftClient.getInstance();
        return client != null && client.world != null && client.player != null && client.currentScreen == null;
    }

    // --- Autonomous Gameplay and Player Control API Implementation ---

    @Override
    public PlayerStateSummary getPlayerState() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.world == null) {
            return PlayerStateSummary.notInGame();
        }

        ClientPlayerEntity player = client.player;

        List<StatusEffectSummary> effects = new ArrayList<>();
        try {
            for (StatusEffectInstance inst : player.getStatusEffects()) {
                String id = inst.getEffectType().getKey().map(k -> k.getValue().toString()).orElse("unknown");
                effects.add(new StatusEffectSummary(id, inst.getAmplifier(), inst.getDuration(), inst.getDuration() / 20.0));
            }
        } catch (Exception ignored) {}

        RegistryWrapper.WrapperLookup lookup = client.world.getRegistryManager();
        Map<String, ItemStackSummary> armorMap = new HashMap<>();
        try {
            armorMap.put("head", ExternalAccessoriesCompat.convertStack(player.getInventory().getArmorStack(3), lookup));
            armorMap.put("chest", ExternalAccessoriesCompat.convertStack(player.getInventory().getArmorStack(2), lookup));
            armorMap.put("legs", ExternalAccessoriesCompat.convertStack(player.getInventory().getArmorStack(1), lookup));
            armorMap.put("feet", ExternalAccessoriesCompat.convertStack(player.getInventory().getArmorStack(0), lookup));
        } catch (Exception ignored) {}

        List<ItemStackSummary> mainInv = new ArrayList<>();
        try {
            for (int i = 0; i < player.getInventory().main.size(); i++) {
                mainInv.add(ExternalAccessoriesCompat.convertStack(player.getInventory().main.get(i), lookup));
            }
        } catch (Exception ignored) {}

        List<AccessorySlotSummary> accessories = ExternalAccessoriesCompat.getEquippedAccessories(player);

        InventorySummary inv = new InventorySummary(
            player.getInventory().selectedSlot,
            ExternalAccessoriesCompat.convertStack(player.getMainHandStack(), lookup),
            ExternalAccessoriesCompat.convertStack(player.getOffHandStack(), lookup),
            armorMap,
            mainInv,
            accessories
        );

        return new PlayerStateSummary(
            true,
            player.getName().getString(),
            player.getUuidAsString(),
            player.getHealth(),
            player.getMaxHealth(),
            player.getHungerManager().getFoodLevel(),
            player.getHungerManager().getSaturationLevel(),
            new Position3D(player.getX(), player.getY(), player.getZ()),
            new Rotation2D(player.getYaw(), player.getPitch()),
            new Position3D(player.getVelocity().x, player.getVelocity().y, player.getVelocity().z),
            new MovementStates(
                player.isSprinting(),
                player.isSneaking(),
                client.options != null && client.options.jumpKey.isPressed(),
                player.isFallFlying(),
                player.isTouchingWater(),
                player.isSubmergedInWater()
            ),
            effects,
            inv,
            Collections.emptyList(),
            client.currentScreen != null ? client.currentScreen.getClass().getSimpleName() : null,
            getWorldName(),
            getDimension(),
            isPaused()
        );
    }

    @Override
    public GameplayActionResult setPlayerLook(float yaw, float pitch) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("LOOK", "Player not in game");
        }
        client.execute(() -> {
            if (client.player != null) {
                client.player.setYaw(yaw);
                client.player.setPitch(Math.max(-90.0f, Math.min(90.0f, pitch)));
            }
        });
        return GameplayActionResult.ok("LOOK", "Updated player look to yaw=" + yaw + ", pitch=" + pitch);
    }

    @Override
    public GameplayActionResult applyPlayerInput(float forward, float sideways, boolean jump, boolean sneak, boolean sprint, int durationMs) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("INPUT", "Player not in game");
        }
        client.execute(() -> {
            if (client.options != null) {
                client.options.forwardKey.setPressed(forward > 0);
                client.options.backKey.setPressed(forward < 0);
                client.options.leftKey.setPressed(sideways < 0);
                client.options.rightKey.setPressed(sideways > 0);
                client.options.jumpKey.setPressed(jump);
                client.options.sneakKey.setPressed(sneak);
                client.options.sprintKey.setPressed(sprint);
            }
        });
        if (durationMs > 0) {
            Thread.startVirtualThread(() -> {
                try {
                    Thread.sleep(durationMs);
                } catch (InterruptedException ignored) {}
                client.execute(() -> {
                    if (client.options != null) {
                        client.options.forwardKey.setPressed(false);
                        client.options.backKey.setPressed(false);
                        client.options.leftKey.setPressed(false);
                        client.options.rightKey.setPressed(false);
                        client.options.jumpKey.setPressed(false);
                        client.options.sneakKey.setPressed(false);
                        client.options.sprintKey.setPressed(false);
                    }
                });
            });
        }
        return GameplayActionResult.ok("INPUT", "Applied input for " + durationMs + "ms");
    }

    private static <T> T runOnClientSync(MinecraftClient client, Supplier<T> task, long timeoutSeconds) throws Exception {
        return LiveThreadExecutor.runOnClientSync(client, task, timeoutSeconds);
    }

    private static <T> T runOnServerSync(IntegratedServer server, Supplier<T> task, long timeoutSeconds) throws Exception {
        return LiveThreadExecutor.runOnServerSync(server, task, timeoutSeconds);
    }

    private static <T> T withSneakOverride(MinecraftClient client, boolean sneak, Supplier<T> action) {
        if (!sneak || client.player == null) {
            return action.get();
        }
        ClientPlayerEntity player = client.player;
        boolean prevInputSneaking = player.input != null && player.input.sneaking;
        boolean prevEntitySneaking = player.isSneaking();
        boolean sentPressPacket = false;

        if (!prevInputSneaking) {
            if (player.input != null) {
                player.input.sneaking = true;
            }
            player.setSneaking(true);
            if (player.networkHandler != null) {
                player.networkHandler.sendPacket(
                    new ClientCommandC2SPacket(player, ClientCommandC2SPacket.Mode.PRESS_SHIFT_KEY)
                );
                sentPressPacket = true;
            }
        }
        try {
            return action.get();
        } finally {
            if (sentPressPacket && player.networkHandler != null) {
                player.networkHandler.sendPacket(
                    new ClientCommandC2SPacket(player, ClientCommandC2SPacket.Mode.RELEASE_SHIFT_KEY)
                );
            }
            if (player.input != null) {
                player.input.sneaking = prevInputSneaking;
            }
            player.setSneaking(prevEntitySneaking);
        }
    }

    @Override
    public GameplayActionResult performPlayerAction(String action, String hand, int durationMs) {
        return performPlayerAction(action, hand, durationMs, false);
    }

    @Override
    public GameplayActionResult performPlayerAction(String action, String hand, int durationMs, boolean sneak) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("ACTION", "Player not in game");
        }
        String act = (action != null) ? action.toUpperCase(Locale.ROOT) : "USE";
        Hand h = "OFF_HAND".equalsIgnoreCase(hand) ? Hand.OFF_HAND : Hand.MAIN_HAND;

        if ("USE".equals(act)) {
            if (client.interactionManager == null || client.world == null) {
                return GameplayActionResult.failed("USE", "Interaction manager or world not available");
            }
            try {
                return runOnClientSync(client, () -> withSneakOverride(client, sneak, () -> {
                    ClientPlayerEntity player = client.player;
                    if (player == null || client.interactionManager == null || client.world == null) {
                        return GameplayActionResult.failed("USE", "Player not in game");
                    }
                    ActionResult result = ActionResult.PASS;
                    String targetKind = "MISS";

                    if (client.crosshairTarget != null) {
                        if (client.crosshairTarget.getType() == HitResult.Type.ENTITY) {
                            targetKind = "ENTITY";
                            EntityHitResult ehr = (EntityHitResult) client.crosshairTarget;
                            Entity targetEnt = ehr.getEntity();
                            if (!client.world.getWorldBorder().contains(targetEnt.getBlockPos())) {
                                return GameplayActionResult.ok("USE", "Target entity outside world border", Map.of("action_result", "PASS", "sneak", sneak));
                            }
                            result = client.interactionManager.interactEntityAtLocation(player, targetEnt, ehr, h);
                            if (!result.isAccepted()) {
                                result = client.interactionManager.interactEntity(player, targetEnt, h);
                            }
                            if (result.isAccepted()) {
                                if (result.shouldSwingHand()) {
                                    player.swingHand(h);
                                }
                                return GameplayActionResult.ok(
                                    "USE",
                                    "Interacted with entity on " + h.name() + " (" + result.name() + ")",
                                    Map.of("action_result", result.name(), "sneak", sneak, "target", targetKind)
                                );
                            }
                        } else if (client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
                            targetKind = "BLOCK";
                            BlockHitResult bhr = (BlockHitResult) client.crosshairTarget;
                            result = client.interactionManager.interactBlock(player, h, bhr);
                            if (result.isAccepted()) {
                                if (result.shouldSwingHand()) {
                                    player.swingHand(h);
                                }
                                return GameplayActionResult.ok(
                                    "USE",
                                    "Interacted with block on " + h.name() + " (" + result.name() + ")",
                                    Map.of("action_result", result.name(), "sneak", sneak, "target", targetKind)
                                );
                            }
                            if (result == ActionResult.FAIL) {
                                return GameplayActionResult.ok(
                                    "USE",
                                    "Block interaction returned FAIL on " + h.name(),
                                    Map.of("action_result", result.name(), "sneak", sneak, "target", targetKind)
                                );
                            }
                        }
                    }

                    result = client.interactionManager.interactItem(player, h);
                    if (result.shouldSwingHand()) {
                        player.swingHand(h);
                    }
                    return GameplayActionResult.ok(
                        "USE",
                        "Executed USE (" + targetKind + ") on " + h.name() + " -> " + result.name(),
                        Map.of("action_result", result.name(), "sneak", sneak, "target", targetKind)
                    );
                }), 5);
            } catch (Exception e) {
                LOGGER.warning("[Gameplay] USE action failed: " + e.getMessage());
                return GameplayActionResult.failed("USE", "USE action failed: " + e.getMessage());
            }
        }

        client.execute(() -> {
            try {
                switch (act) {
                    case "ATTACK":
                        if (client.options != null) {
                            client.options.attackKey.setPressed(true);
                        }
                        break;
                    case "EAT":
                        if (client.options != null) {
                            client.options.useKey.setPressed(true);
                        }
                        break;
                    case "SWAP_HANDS":
                        if (client.player != null && client.player.networkHandler != null) {
                            client.player.networkHandler.sendPacket(new PlayerActionC2SPacket(
                                PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND,
                                BlockPos.ORIGIN,
                                Direction.DOWN
                            ));
                        }
                        break;
                    case "DROP":
                        if (client.player != null) {
                            client.player.dropSelectedItem(false);
                        }
                        break;
                    case "DOUBLE_JUMP":
                        if (client.options != null) {
                            client.options.jumpKey.setPressed(true);
                        }
                        break;
                }
            } catch (Exception e) {
                LOGGER.warning("[Gameplay] Action " + act + " failed: " + e.getMessage());
            }
        });

        int holdTime = act.equals("EAT") ? Math.max(1600, durationMs) : Math.max(100, durationMs);
        if (act.equals("EAT") || act.equals("ATTACK") || act.equals("DOUBLE_JUMP")) {
            Thread.startVirtualThread(() -> {
                try {
                    Thread.sleep(holdTime);
                } catch (InterruptedException ignored) {}
                client.execute(() -> {
                    if (client.options != null) {
                        client.options.useKey.setPressed(false);
                        client.options.attackKey.setPressed(false);
                        client.options.jumpKey.setPressed(false);
                    }
                });
            });
        }
        return GameplayActionResult.ok(act, "Executed action " + act + " on " + hand);
    }

    @Override
    public GameplayActionResult equipItem(int sourceSlot, String destination) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("EQUIP", "Player not in game");
        }
        String dest = (destination != null) ? destination.toUpperCase() : "MAIN_HAND";
        client.execute(() -> {
            try {
                if ("MAIN_HAND".equals(dest) && sourceSlot >= 0 && sourceSlot <= 8) {
                    client.player.getInventory().selectedSlot = sourceSlot;
                    if (client.player.networkHandler != null) {
                        client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(sourceSlot));
                    }
                } else if (client.interactionManager != null && client.player.currentScreenHandler != null) {
                    int syncId = client.player.currentScreenHandler.syncId;
                    client.interactionManager.clickSlot(syncId, sourceSlot, 0, SlotActionType.QUICK_MOVE, client.player);
                }
            } catch (Exception e) {
                LOGGER.warning("[Gameplay] Equip failed: " + e.getMessage());
            }
        });
        return GameplayActionResult.ok("EQUIP", "Equipped slot " + sourceSlot + " to " + dest);
    }

    @Override
    public GameplayActionResult giveItem(String itemId, int count, String customName) {
        return giveItem(itemId, count, customName, Collections.emptyList(), Collections.emptyMap(), null);
    }

    @Override
    public GameplayActionResult giveItem(String itemId, int count, String customName, List<String> lore, Map<String, String> customData) {
        return giveItem(itemId, count, customName, lore, customData, null);
    }

    @Override
    public GameplayActionResult giveItem(String itemId, int count, String customName, List<String> lore, Map<String, String> customData, String componentsSnbt) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("GIVE", "Player not in game");
        }
        if (itemId == null || itemId.isBlank()) {
            return GameplayActionResult.failed("GIVE", "Item ID cannot be empty");
        }
        int cnt = Math.max(1, count);
        String cleanId = itemId.startsWith("minecraft:") || itemId.contains(":") ? itemId : "minecraft:" + itemId;
        Identifier parsedId = Identifier.tryParse(cleanId);
        if (parsedId == null || !Registries.ITEM.containsId(parsedId)) {
            return GameplayActionResult.failed("GIVE", "Unknown item ID: " + cleanId);
        }
        Item item = Registries.ITEM.get(parsedId);
        if (item == Items.AIR) {
            return GameplayActionResult.failed("GIVE", "Cannot give minecraft:air");
        }

        IntegratedServer server = client.getServer();
        if (server != null) {
            try {
                return runOnServerSync(server, () -> {
                    ServerPlayerEntity player = server.getPlayerManager().getPlayer(client.player.getUuid());
                    if (player == null) {
                        return GameplayActionResult.failed("GIVE", "Server player not found");
                    }
                    ItemStack stack = new ItemStack(item, cnt);
                    if (componentsSnbt != null && !componentsSnbt.isBlank()) {
                        try {
                            ComponentChanges changes = FabricTransferCompat.parseComponentChanges(
                                cleanId,
                                componentsSnbt,
                                server.getRegistryManager()
                            );
                            if (changes != null && !changes.isEmpty()) {
                                stack.applyChanges(changes);
                            }
                        } catch (IllegalArgumentException ex) {
                            return GameplayActionResult.failed("GIVE", ex.getMessage());
                        }
                    }
                    if (customName != null && !customName.isBlank()) {
                        stack.set(DataComponentTypes.CUSTOM_NAME, Text.literal(customName));
                    }
                    if (lore != null && !lore.isEmpty()) {
                        List<Text> lines = new ArrayList<>();
                        for (String l : lore) {
                            lines.add(Text.literal(l));
                        }
                        stack.set(DataComponentTypes.LORE, new LoreComponent(lines));
                    }
                    if (customData != null && !customData.isEmpty()) {
                        NbtCompound tag = new NbtCompound();
                        for (Map.Entry<String, String> entry : customData.entrySet()) {
                            tag.putString(entry.getKey(), entry.getValue());
                        }
                        stack.set(DataComponentTypes.CUSTOM_DATA, NbtComponent.of(tag));
                    }
                    player.getInventory().insertStack(stack);
                    if (player.currentScreenHandler != null) {
                        player.currentScreenHandler.sendContentUpdates();
                    }
                    return GameplayActionResult.ok("GIVE", "Directly gave item " + cleanId + " x" + cnt + " via IntegratedServer");
                }, 5);
            } catch (Exception e) {
                return GameplayActionResult.failed("GIVE", "Failed to give item: " + e.getMessage());
            }
        }

        // Fallback for non-integrated environments
        String cmd = "give @p " + cleanId + (componentsSnbt != null && componentsSnbt.trim().startsWith("[") ? componentsSnbt.trim() : "") + " " + cnt;
        client.execute(() -> {
            if (client.player != null && client.player.networkHandler != null) {
                client.player.networkHandler.sendCommand(cmd);
            }
        });
        return GameplayActionResult.ok("GIVE", "Sent command to give item: " + cmd);
    }

    @Override
    public GameplayActionResult damagePlayer(float amount, String damageType) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("DAMAGE", "Player not in game");
        }
        IntegratedServer server = client.getServer();
        if (server != null) {
            server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayer(client.player.getUuid());
                if (player != null) {
                    DamageSource src = "magic".equalsIgnoreCase(damageType)
                        ? player.getDamageSources().magic()
                        : player.getDamageSources().generic();
                    player.damage(src, amount);
                }
            });
            return GameplayActionResult.ok("DAMAGE", "Applied " + amount + " " + damageType + " damage via IntegratedServer");
        }
        return executeCommand("/damage @s " + amount);
    }

    @Override
    public GameplayActionResult setPlayerHealth(float health) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("SET_HEALTH", "Player not in game");
        }
        IntegratedServer server = client.getServer();
        if (server != null) {
            float targetHealth = Math.max(0.5f, health);
            server.execute(() -> {
                ServerPlayerEntity player = server.getPlayerManager().getPlayer(client.player.getUuid());
                if (player != null) {
                    player.setHealth(targetHealth);
                }
            });
            return GameplayActionResult.ok("SET_HEALTH", "Set player health to " + targetHealth + " via IntegratedServer");
        }
        return GameplayActionResult.failed("SET_HEALTH", "Direct health control requires IntegratedServer authority");
    }

    @Override
    public GameplayActionResult executeCommand(String command) {
        return commandDriver.executeCommand(command);
    }

    @Override
    public CommandBatchResult executeCommandBatch(List<String> commands, boolean stopOnError, boolean includeFeedback) {
        return commandDriver.executeCommandBatch(commands, stopOnError, includeFeedback);
    }

    @Override
    public ScreenshotSummary captureScreenshot(String filenamePrefix) {
        return screenshotDriver.captureScreenshot(filenamePrefix, "full", 24, false, false, false);
    }

    @Override
    public ScreenshotSummary captureScreenshot(
        String filenamePrefix,
        String crop,
        int cropMargin,
        boolean annotate,
        boolean annotateEmptySlots,
        boolean grid
    ) {
        return screenshotDriver.captureScreenshot(filenamePrefix, crop, cropMargin, annotate, annotateEmptySlots, grid);
    }

    @Override
    public GameplayActionResult emergencyStop() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null) {
            client.execute(() -> {
                if (client.options != null) {
                    client.options.forwardKey.setPressed(false);
                    client.options.backKey.setPressed(false);
                    client.options.leftKey.setPressed(false);
                    client.options.rightKey.setPressed(false);
                    client.options.jumpKey.setPressed(false);
                    client.options.sneakKey.setPressed(false);
                    client.options.sprintKey.setPressed(false);
                    client.options.attackKey.setPressed(false);
                    client.options.useKey.setPressed(false);
                }
            });
        }
        return GameplayActionResult.ok("EMERGENCY_STOP", "All inputs and keys released.");
    }

    @Override
    public GuiStateSummary getGuiState() {
        return guiDriver.getGuiState();
    }

    @Override
    public GameplayActionResult openInventoryScreen() {
        return guiDriver.openInventoryScreen();
    }

    @Override
    public GameplayActionResult closeActiveScreen() {
        return guiDriver.closeActiveScreen();
    }

    @Override
    public GameplayActionResult clickGuiSlot(int slotId, int button, String actionType) {
        return guiDriver.clickGuiSlot(slotId, button, actionType);
    }

    @Override
    public GameplayActionResult clickGuiButton(int widgetIndex, String widgetLabel) {
        return guiDriver.clickGuiButton(widgetIndex, widgetLabel);
    }

    @Override
    public GameplayActionResult writeGuiText(String text) {
        return guiDriver.writeGuiText(text);
    }

    @Override
    public GameplayActionResult guiMouseInteract(
        double x,
        double y,
        int button,
        String action,
        double scrollDelta,
        double horizontalDelta,
        boolean shift,
        boolean ctrl
    ) {
        return guiDriver.guiMouseInteract(x, y, button, action, scrollDelta, horizontalDelta, shift, ctrl);
    }

    @Override
    public GuiActResult guiAct(
        String selector,
        int button,
        String action,
        double scrollDelta,
        double horizontalDelta,
        boolean shift,
        boolean ctrl,
        int waitTicks
    ) {
        return guiDriver.guiAct(selector, button, action, scrollDelta, horizontalDelta, shift, ctrl, waitTicks);
    }

    @Override
    public WorldCheckpointSummary createWorldCheckpoint(
        String checkpointId,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        boolean includePlayer
    ) {
        return checkpointDriver.createCheckpoint(checkpointId, minX, minY, minZ, maxX, maxY, maxZ, includePlayer);
    }

    @Override
    public WorldRollbackResult rollbackWorldCheckpoint(String checkpointId) {
        return checkpointDriver.rollbackCheckpoint(checkpointId);
    }

    @Override
    public List<WorldCheckpointSummary> listWorldCheckpoints() {
        return checkpointDriver.listCheckpoints();
    }

    @Override
    public TickControlResult controlTicks(String action, int ticks, float rate, boolean wait) {
        return checkpointDriver.controlTicks(action, ticks, rate, wait);
    }

    @Override
    public MixinInspectionPayloads.MixinInspectionResponse inspectMixins(String targetClass, String modIdFilter) {
        return LiveMixinInspector.inspect(targetClass, modIdFilter);
    }

    @Override
    public List<LiveErrorRingBuffer.CapturedError> queryLiveErrors(long sinceId, int limit) {
        return BridgeRuntimeHooks.getErrorBuffer().query(sinceId, limit);
    }

    @Override
    public TargetSummary getTarget() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.crosshairTarget == null) {
            return TargetSummary.miss();
        }

        if (client.crosshairTarget.getType() == HitResult.Type.BLOCK) {
            BlockHitResult bhr = (BlockHitResult) client.crosshairTarget;
            BlockPos bp = bhr.getBlockPos();
            String bId = (client.world != null) ? Registries.BLOCK.getId(client.world.getBlockState(bp).getBlock()).toString() : "unknown";
            double dist = client.player != null ? client.player.getEyePos().distanceTo(bhr.getPos()) : 0.0;
            return new TargetSummary("BLOCK", new Position3D(bp.getX(), bp.getY(), bp.getZ()), bId, bhr.getSide().getName(), null, null, null, dist);
        } else if (client.crosshairTarget.getType() == HitResult.Type.ENTITY) {
            EntityHitResult ehr = (EntityHitResult) client.crosshairTarget;
            Entity ent = ehr.getEntity();
            double dist = client.player != null ? client.player.getEyePos().distanceTo(ehr.getPos()) : 0.0;
            return new TargetSummary("ENTITY", null, null, null, ent.getUuidAsString(), Registries.ENTITY_TYPE.getId(ent.getType()).toString(), ent.getName().getString(), dist);
        }
        return TargetSummary.miss();
    }

    @Override
    public GameplayActionResult lookAt(double targetX, double targetY, double targetZ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("LOOK_AT", "Player not in game");
        }
        client.execute(() -> {
            if (client.player != null) {
                double dx = targetX - client.player.getX();
                double dy = targetY - client.player.getEyeY();
                double dz = targetZ - client.player.getZ();
                double r = Math.sqrt(dx * dx + dz * dz);
                float yaw = (float) (Math.atan2(dz, dx) * 180.0 / Math.PI) - 90.0f;
                float pitch = (float) (-(Math.atan2(dy, r) * 180.0 / Math.PI));
                client.player.setYaw(yaw);
                client.player.setPitch(pitch);
            }
        });
        return GameplayActionResult.ok("LOOK_AT", "Oriented gaze to target (" + targetX + ", " + targetY + ", " + targetZ + ")");
    }

    @Override
    public GameplayActionResult mineBlock(int x, int y, int z, int durationMs) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.interactionManager == null) {
            return GameplayActionResult.failed("MINE", "Interaction manager not available");
        }
        client.execute(() -> {
            BlockPos pos = new BlockPos(x, y, z);
            client.interactionManager.attackBlock(pos, Direction.UP);
            client.interactionManager.updateBlockBreakingProgress(pos, Direction.UP);
        });
        return GameplayActionResult.ok("MINE", "Mined block at (" + x + ", " + y + ", " + z + ") for " + durationMs + "ms");
    }

    @Override
    public GameplayActionResult placeBlock(int x, int y, int z, String face) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.interactionManager == null) {
            return GameplayActionResult.failed("PLACE", "Interaction manager not available");
        }
        Direction dir = Direction.byName(face != null ? face.toLowerCase() : "up");
        if (dir == null) dir = Direction.UP;
        final Direction finalDir = dir;
        client.execute(() -> {
            BlockPos pos = new BlockPos(x, y, z);
            BlockHitResult bhr = new BlockHitResult(new Vec3d(x + 0.5, y + 0.5, z + 0.5), finalDir, pos, false);
            client.interactionManager.interactBlock(client.player, Hand.MAIN_HAND, bhr);
        });
        return GameplayActionResult.ok("PLACE", "Placed held block at (" + x + ", " + y + ", " + z + ") face=" + dir.getName());
    }

    @Override
    public GameplayActionResult interactBlock(int x, int y, int z, String face, String hand, boolean sneak, boolean insideBlock) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || client.interactionManager == null) {
            return GameplayActionResult.failed("INTERACT_BLOCK", "Interaction manager not available");
        }
        Direction dir = Direction.byName(face != null ? face.trim().toLowerCase(Locale.ROOT) : "up");
        if (dir == null) {
            dir = Direction.UP;
        }
        final Direction finalDir = dir;
        final Hand h = "OFF_HAND".equalsIgnoreCase(hand) ? Hand.OFF_HAND : Hand.MAIN_HAND;

        try {
            return runOnClientSync(client, () -> withSneakOverride(client, sneak, () -> {
                if (client.player == null || client.interactionManager == null) {
                    return GameplayActionResult.failed("INTERACT_BLOCK", "Player or interaction manager not available");
                }
                BlockPos pos = new BlockPos(x, y, z);
                Vec3d hitPos = Vec3d.ofCenter(pos).add(
                    finalDir.getOffsetX() * 0.5,
                    finalDir.getOffsetY() * 0.5,
                    finalDir.getOffsetZ() * 0.5
                );
                BlockHitResult bhr = new BlockHitResult(hitPos, finalDir, pos, insideBlock);
                ActionResult res = client.interactionManager.interactBlock(client.player, h, bhr);
                if (res.shouldSwingHand()) {
                    client.player.swingHand(h);
                }
                return GameplayActionResult.ok(
                    "INTERACT_BLOCK",
                    "Interacted with block at (" + x + ", " + y + ", " + z + ") face=" + finalDir.getName() + " hand=" + h.name() + " sneak=" + sneak + " -> " + res.name(),
                    Map.of(
                        "action_result", res.name(),
                        "sneak", sneak,
                        "hand", h.name(),
                        "face", finalDir.getName()
                    )
                );
            }), 5);
        } catch (Exception e) {
            return GameplayActionResult.failed("INTERACT_BLOCK", "Block interaction failed: " + e.getMessage());
        }
    }

    @Override
    public GameplayActionResult equipAccessory(int sourceSlot, String targetAccessorySlot) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("EQUIP_ACCESSORY", "Player not in game");
        }
        client.execute(() -> {
            ItemStack stack = client.player.getInventory().getStack(sourceSlot);
            boolean success = ExternalAccessoriesCompat.equipAccessory(client.player, stack, targetAccessorySlot);
            if (success) {
                client.player.getInventory().removeStack(sourceSlot, 1);
            }
        });
        return GameplayActionResult.ok("EQUIP_ACCESSORY", "Equipped item from slot " + sourceSlot + " into accessory slot: " + targetAccessorySlot);
    }

    @Override
    public GameplayActionResult selectHotbarSlot(int slotIndex) {
        if (slotIndex < 0 || slotIndex > 8) {
            return GameplayActionResult.failed("HOTBAR", "Slot index must be between 0 and 8, got: " + slotIndex);
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return GameplayActionResult.failed("HOTBAR", "Player not in game");
        }
        client.execute(() -> {
            client.player.getInventory().selectedSlot = slotIndex;
            if (client.player.networkHandler != null) {
                client.player.networkHandler.sendPacket(new UpdateSelectedSlotC2SPacket(slotIndex));
            }
        });
        return GameplayActionResult.ok("HOTBAR", "Active hotbar slot set to " + slotIndex);
    }

    @Override
    public List<net.engineeringbridge.telemetry.ChatRingBuffer.ChatEntry> getRecentChat(int limit, String query) {
        if (net.engineeringbridge.MinecraftBridgeMod.getInstance() != null && net.engineeringbridge.MinecraftBridgeMod.getInstance().getChatBuffer() != null) {
            return net.engineeringbridge.MinecraftBridgeMod.getInstance().getChatBuffer().getRecentMessages(limit, query);
        }
        return Collections.emptyList();
    }

    @Override
    public GameplayActionResult pressKey(int keyCode, String keyName, int durationMs) {
        int code = keyCode;
        if (code <= 0 && keyName != null) {
            String upper = keyName.trim().toUpperCase();
            switch (upper) {
                case "ESCAPE", "ESC" -> code = GLFW.GLFW_KEY_ESCAPE;
                case "ENTER", "RETURN" -> code = GLFW.GLFW_KEY_ENTER;
                case "TAB" -> code = GLFW.GLFW_KEY_TAB;
                case "SPACE" -> code = GLFW.GLFW_KEY_SPACE;
                case "BACKSPACE" -> code = GLFW.GLFW_KEY_BACKSPACE;
                case "UP" -> code = GLFW.GLFW_KEY_UP;
                case "DOWN" -> code = GLFW.GLFW_KEY_DOWN;
                case "LEFT" -> code = GLFW.GLFW_KEY_LEFT;
                case "RIGHT" -> code = GLFW.GLFW_KEY_RIGHT;
                case "F1" -> code = GLFW.GLFW_KEY_F1;
                case "F3" -> code = GLFW.GLFW_KEY_F3;
                case "F5" -> code = GLFW.GLFW_KEY_F5;
                default -> {
                    if (upper.length() == 1) {
                        char ch = upper.charAt(0);
                        if (ch >= 'A' && ch <= 'Z') code = GLFW.GLFW_KEY_A + (ch - 'A');
                        else if (ch >= '0' && ch <= '9') code = GLFW.GLFW_KEY_0 + (ch - '0');
                    }
                }
            }
        }
        if (code <= 0) {
            return GameplayActionResult.failed("KEY_PRESS", "Unrecognized or invalid key: code=" + keyCode + ", name=" + keyName);
        }
        final int finalCode = code;
        final int finalDuration = Math.max(20, Math.min(durationMs, 5000));

        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            return GameplayActionResult.failed("KEY_PRESS", "MinecraftClient is null");
        }

        client.execute(() -> {
            try {
                if (client.currentScreen != null) {
                    if (finalCode == GLFW.GLFW_KEY_ESCAPE) {
                        client.currentScreen.close();
                    } else {
                        client.currentScreen.keyPressed(finalCode, 0, 0);
                    }
                } else {
                    if (finalCode == GLFW.GLFW_KEY_ESCAPE) {
                        client.openGameMenu(false);
                    } else {
                        InputUtil.Key inputKey = InputUtil.fromKeyCode(finalCode, 0);
                        KeyBinding.setKeyPressed(inputKey, true);
                        KeyBinding.onKeyPressed(inputKey);
                        CompletableFuture.delayedExecutor(finalDuration, TimeUnit.MILLISECONDS).execute(() -> {
                            client.execute(() -> KeyBinding.setKeyPressed(inputKey, false));
                        });
                    }
                }
            } catch (Throwable t) {
                LOGGER.warning("Error injecting key press " + finalCode + ": " + t.getMessage());
            }
        });

        return GameplayActionResult.ok("KEY_PRESS", "Injected key press: code=" + finalCode + ", name=" + keyName + " for " + finalDuration + "ms");
    }

    // ==========================================
    // Autonomous World Perception 3.0 Live Engine
    // ==========================================

    private final Map<String, ObservationSnapshotSummary> liveSnapshots = new ConcurrentHashMap<>();
    private final Map<String, String> liveWatchedBlocks = new ConcurrentHashMap<>();

    private ItemStackSummary convertItemStack(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return ItemStackSummary.empty();
        String id = Registries.ITEM.getId(stack.getItem()).toString();
        String name = stack.getName().getString();
        return new ItemStackSummary(id, stack.getCount(), name, List.of(), false, Map.of());
    }

    private EntityInspectionSummary convertEntityToSummary(Entity e, MinecraftClient client) {
        String uuid = e.getUuidAsString();
        Identifier entTypeId = Registries.ENTITY_TYPE.getId(e.getType());
        String entType = entTypeId.toString();

        String category = "OTHER";
        if (e instanceof Monster) category = "MONSTER";
        else if (e instanceof PassiveEntity) category = "CREATURE";
        else if (e instanceof PlayerEntity) category = "PLAYER";
        else if (e instanceof ItemEntity) category = "ITEM";
        else if (e instanceof ProjectileEntity) category = "PROJECTILE";
        else if (e instanceof VehicleEntity) category = "VEHICLE";

        String customName = e.hasCustomName() && e.getCustomName() != null ? e.getCustomName().getString() : e.getName().getString();
        Position3D pos = new Position3D(e.getX(), e.getY(), e.getZ());
        Vec3d vel = e.getVelocity();
        Position3D vel3d = new Position3D(vel.x, vel.y, vel.z);
        Rotation2D rot = new Rotation2D(e.getYaw(), e.getPitch());
        float headYaw = e.getHeadYaw();

        Box bb = e.getBoundingBox();
        BoundingBoxSummary bbSummary = (bb != null) ?
            new BoundingBoxSummary(bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ) : null;

        boolean onGround = e.isOnGround();
        boolean inWater = e.isTouchingWater();
        boolean inLava = e.isInLava();
        boolean glowing = e.isGlowing();
        boolean invisible = e.isInvisible();
        boolean isSneaking = e.isSneaking();
        boolean isSprinting = e.isSprinting();
        boolean isAlive = e.isAlive();

        Float health = null;
        Float maxHealth = null;
        Float absorption = null;
        Integer air = e.getAir();
        List<StatusEffectSummary> activeEffects = new ArrayList<>();
        ItemStackSummary mainHand = ItemStackSummary.empty();
        ItemStackSummary offHand = ItemStackSummary.empty();
        ItemStackSummary headArmor = ItemStackSummary.empty();
        ItemStackSummary chestArmor = ItemStackSummary.empty();
        ItemStackSummary legsArmor = ItemStackSummary.empty();
        ItemStackSummary feetArmor = ItemStackSummary.empty();

        if (e instanceof LivingEntity le) {
            health = le.getHealth();
            maxHealth = le.getMaxHealth();
            absorption = le.getAbsorptionAmount();
            for (StatusEffectInstance sei : le.getStatusEffects()) {
                String effId = Registries.STATUS_EFFECT.getId(sei.getEffectType().value()).toString();
                activeEffects.add(new StatusEffectSummary(effId, sei.getAmplifier(), sei.getDuration(), sei.getDuration() / 20.0));
            }
            mainHand = convertItemStack(le.getMainHandStack());
            offHand = convertItemStack(le.getOffHandStack());
            headArmor = convertItemStack(le.getEquippedStack(net.minecraft.entity.EquipmentSlot.HEAD));
            chestArmor = convertItemStack(le.getEquippedStack(net.minecraft.entity.EquipmentSlot.CHEST));
            legsArmor = convertItemStack(le.getEquippedStack(net.minecraft.entity.EquipmentSlot.LEGS));
            feetArmor = convertItemStack(le.getEquippedStack(net.minecraft.entity.EquipmentSlot.FEET));
        }

        ItemStackSummary droppedItem = null;
        if (e instanceof ItemEntity ie) {
            droppedItem = convertItemStack(ie.getStack());
        }

        double distanceToPlayer = (client.player != null) ? client.player.distanceTo(e) : 0.0;
        boolean lineOfSight = (client.player != null) && client.player.canSee(e);
        boolean reachable = distanceToPlayer <= 4.5;

        Map<String, String> extra = new HashMap<>();
        if (e.isInvulnerable()) extra.put("invulnerable", "true");
        if (e.hasVehicle()) extra.put("hasVehicle", "true");

        return new EntityInspectionSummary(
            uuid, entType, category, customName, pos, vel3d, rot, headYaw, bbSummary,
            e.getWidth(), e.getHeight(), onGround, inWater, inLava, glowing, invisible,
            isSneaking, isSprinting, isAlive, health, maxHealth, absorption, air,
            activeEffects, mainHand, offHand, headArmor, chestArmor, legsArmor, feetArmor,
            droppedItem, distanceToPlayer, lineOfSight, reachable, extra,
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    private boolean isChunkActuallyLoaded(net.minecraft.client.world.ClientWorld world, int chunkX, int chunkZ) {
        if (world == null) return false;
        var cm = world.getChunkManager();
        if (cm == null || !cm.isChunkLoaded(chunkX, chunkZ)) return false;
        var chunk = cm.getWorldChunk(chunkX, chunkZ, false);
        return chunk != null && !chunk.isEmpty();
    }

    @Override
    public BlockInspectionSummary inspectBlock(int x, int y, int z) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return BlockInspectionSummary.notLoaded(x, y, z, getDimension());
        }
        int chunkX = x >> 4;
        int chunkZ = z >> 4;
        if (!isChunkActuallyLoaded(client.world, chunkX, chunkZ)) {
            return BlockInspectionSummary.notLoaded(x, y, z, getDimension());
        }

        BlockPos pos = new BlockPos(x, y, z);
        BlockState state = client.world.getBlockState(pos);
        if (state.isOf(net.minecraft.block.Blocks.VOID_AIR) && y >= client.world.getBottomY() && y < client.world.getTopY()) {
            return BlockInspectionSummary.notLoaded(x, y, z, getDimension());
        }
        Block block = state.getBlock();
        Identifier blockId = Registries.BLOCK.getId(block);
        Map<String, String> properties = new LinkedHashMap<>();
        for (Property<?> prop : state.getProperties()) {
            properties.put(prop.getName(), formatPropertyValue(state, prop));
        }

        boolean solid = state.isOpaque();
        boolean transparent = state.isTransparent(client.world, pos);
        boolean air = state.isAir();
        boolean liquid = !state.getFluidState().isEmpty();
        boolean replaceable = state.isReplaceable();
        boolean burnable = state.isBurnable();
        boolean requiresTool = state.isToolRequired();
        float hardness = state.getHardness(client.world, pos);
        int lightLevel = client.world.getLightLevel(pos);
        int blockLight = client.world.getLightLevel(LightType.BLOCK, pos);
        int skyLight = client.world.getLightLevel(LightType.SKY, pos);

        List<BoundingBoxSummary> collisionBoxes = new ArrayList<>();
        try {
            VoxelShape cs = state.getCollisionShape(client.world, pos);
            for (Box b : cs.getBoundingBoxes()) {
                collisionBoxes.add(new BoundingBoxSummary(b.minX + x, b.minY + y, b.minZ + z, b.maxX + x, b.maxY + y, b.maxZ + z));
            }
        } catch (Exception ignored) {}

        List<BoundingBoxSummary> outlineBoxes = new ArrayList<>();
        try {
            VoxelShape os = state.getOutlineShape(client.world, pos);
            for (Box b : os.getBoundingBoxes()) {
                outlineBoxes.add(new BoundingBoxSummary(b.minX + x, b.minY + y, b.minZ + z, b.maxX + x, b.maxY + y, b.maxZ + z));
            }
        } catch (Exception ignored) {}

        FluidState fluid = state.getFluidState();
        FluidStateSummary fluidSummary = new FluidStateSummary(
            Registries.FLUID.getId(fluid.getFluid()).toString(),
            fluid.getLevel(),
            fluid.isStill(),
            fluid.isEmpty()
        );

        BlockEntity be = client.world.getBlockEntity(pos);
        String beType = (be != null) ? Registries.BLOCK_ENTITY_TYPE.getId(be.getType()).toString() : null;

        boolean canHarvest = (client.player != null) && client.player.canHarvest(state);
        String effectiveTool = requiresTool ? "required_tool" : "any";

        return new BlockInspectionSummary(
            new Position3D(x, y, z),
            blockId.toString(),
            blockId.getNamespace(),
            properties,
            solid,
            transparent,
            air,
            liquid,
            replaceable,
            burnable,
            requiresTool,
            hardness,
            lightLevel,
            blockLight,
            skyLight,
            collisionBoxes,
            outlineBoxes,
            fluidSummary,
            beType,
            canHarvest,
            effectiveTool,
            new ChunkLocationSummary(chunkX, chunkZ, true),
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    private static <T extends Comparable<T>> String formatPropertyValue(BlockState state, Property<T> prop) {
        T val = state.get(prop);
        return val != null ? prop.name(val) : "";
    }

    @Override
    public PerceptionPayloads.RegionScanResponse scanRegion(PerceptionPayloads.RegionScanRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return new PerceptionPayloads.RegionScanResponse(
                0, 0, false, false, 0, List.of(),
                PerceptionMetadata.notLoaded(getDimension(), "Client world not loaded")
            );
        }

        int minChunkX = request.minX() >> 4;
        int maxChunkX = request.maxX() >> 4;
        int minChunkZ = request.minZ() >> 4;
        int maxChunkZ = request.maxZ() >> 4;

        boolean anyChunkLoaded = false;
        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                if (isChunkActuallyLoaded(client.world, cx, cz)) {
                    anyChunkLoaded = true;
                    break;
                }
            }
            if (anyChunkLoaded) break;
        }

        if (!anyChunkLoaded) {
            return new PerceptionPayloads.RegionScanResponse(
                0, 0, false, false, 0, List.of(),
                PerceptionMetadata.notLoaded(getDimension(), "Target region is entirely unloaded")
            );
        }

        List<BlockInspectionSummary> results = new ArrayList<>();
        int totalScanned = 0;
        int skipped = 0;
        int limit = request.limit() > 0 ? request.limit() : 1024;
        int offset = request.offset();

        for (int y = request.minY(); y <= request.maxY(); y++) {
            for (int z = request.minZ(); z <= request.maxZ(); z++) {
                for (int x = request.minX(); x <= request.maxX(); x++) {
                    totalScanned++;
                    int cx = x >> 4;
                    int cz = z >> 4;
                    if (!isChunkActuallyLoaded(client.world, cx, cz)) {
                        continue;
                    }

                    BlockInspectionSummary block = inspectBlock(x, y, z);
                    if (!request.includeAir() && block.air()) {
                        continue;
                    }
                    if (request.filterBlockIds() != null && !request.filterBlockIds().isEmpty() && !request.filterBlockIds().contains(block.blockId())) {
                        continue;
                    }

                    if (skipped < offset) {
                        skipped++;
                        continue;
                    }

                    if (results.size() < limit) {
                        results.add(block);
                    }
                }
            }
        }

        boolean hasMore = (skipped + results.size()) < totalScanned;
        int nextOffset = offset + results.size();
        return new PerceptionPayloads.RegionScanResponse(
            totalScanned, results.size(), results.size() >= limit, hasMore, nextOffset, results,
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public PerceptionPayloads.BlockSearchResponse searchBlocks(PerceptionPayloads.BlockSearchRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return new PerceptionPayloads.BlockSearchResponse(
                0, List.of(), PerceptionMetadata.notLoaded(getDimension(), "Client world not loaded")
            );
        }

        List<BlockInspectionSummary> matches = new ArrayList<>();
        int ox = request.originX();
        int oy = request.originY();
        int oz = request.originZ();
        int r = request.radius();
        int limit = request.limit() > 0 ? request.limit() : 64;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    int bx = ox + dx;
                    int by = oy + dy;
                    int bz = oz + dz;

                    int cx = bx >> 4;
                    int cz = bz >> 4;
                    if (!isChunkActuallyLoaded(client.world, cx, cz)) continue;

                    BlockInspectionSummary b = inspectBlock(bx, by, bz);
                    boolean match = false;
                    if (request.blockId() != null && request.blockId().equalsIgnoreCase(b.blockId())) {
                        match = true;
                    } else if (request.blockIds() != null && request.blockIds().contains(b.blockId())) {
                        match = true;
                    }
                    if (match) {
                        matches.add(b);
                        if (matches.size() >= limit) break;
                    }
                }
                if (matches.size() >= limit) break;
            }
            if (matches.size() >= limit) break;
        }

        return new PerceptionPayloads.BlockSearchResponse(
            matches.size(), matches, PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public PerceptionPayloads.BlockWatchResponse watchBlock(PerceptionPayloads.BlockWatchRequest request) {
        String key = request.x() + ":" + request.y() + ":" + request.z();
        BlockInspectionSummary current = inspectBlock(request.x(), request.y(), request.z());
        String action = request.action() != null ? request.action().toUpperCase() : "CHECK";

        if ("REGISTER".equals(action)) {
            liveWatchedBlocks.put(key, current.blockId());
            return new PerceptionPayloads.BlockWatchResponse(
                request.x(), request.y(), request.z(), false, current.blockId(), current.blockId(), current,
                PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
            );
        } else if ("UNREGISTER".equals(action)) {
            String prev = liveWatchedBlocks.remove(key);
            return new PerceptionPayloads.BlockWatchResponse(
                request.x(), request.y(), request.z(), false, prev, current.blockId(), current,
                PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
            );
        } else {
            String prev = liveWatchedBlocks.getOrDefault(key, current.blockId());
            boolean hasChanged = !prev.equals(current.blockId());
            return new PerceptionPayloads.BlockWatchResponse(
                request.x(), request.y(), request.z(), hasChanged, prev, current.blockId(), current,
                PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
            );
        }
    }

    @Override
    public ContainerInspectionSummary inspectContainer(int x, int y, int z) {
        return inspectContainer(x, y, z, null, false);
    }

    @Override
    public ContainerInspectionSummary inspectContainer(int x, int y, int z, String side, boolean includeNbt) {
        return inspectContainerOrBlockEntity(x, y, z, side, includeNbt, false);
    }

    @Override
    public ContainerInspectionSummary inspectBlockEntity(int x, int y, int z) {
        return inspectBlockEntity(x, y, z, null);
    }

    @Override
    public ContainerInspectionSummary inspectBlockEntity(int x, int y, int z, String side) {
        return inspectContainerOrBlockEntity(x, y, z, side, true, true);
    }

    private ContainerInspectionSummary inspectContainerOrBlockEntity(
        int x,
        int y,
        int z,
        String side,
        boolean includeNbt,
        boolean blockEntityMode
    ) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return ContainerInspectionSummary.notLoaded(new Position3D(x, y, z), "unknown");
        }
        int cx = x >> 4;
        int cz = z >> 4;
        if (!isChunkActuallyLoaded(client.world, cx, cz)) {
            return ContainerInspectionSummary.notLoaded(new Position3D(x, y, z), getDimension());
        }

        Direction requestedSide = null;
        if (side != null && !side.isBlank() && !"null".equalsIgnoreCase(side.trim())) {
            requestedSide = Direction.byName(side.trim().toLowerCase(Locale.ROOT));
            if (requestedSide == null) {
                return ContainerInspectionSummary.notAccessible(
                    new Position3D(x, y, z),
                    getDimension(),
                    "Invalid side parameter '" + side + "'. Expected one of: north, south, east, west, up, down."
                );
            }
        }

        BlockPos pos = new BlockPos(x, y, z);
        IntegratedServer server = client.getServer();
        final Direction finalRequestedSide = requestedSide;
        final String dimension = getDimension();

        if (server != null) {
            try {
                return runOnServerSync(server, () -> {
                    ServerWorld sw = server.getWorld(client.world.getRegistryKey());
                    if (sw == null) {
                        return ContainerInspectionSummary.notLoaded(new Position3D(x, y, z), dimension);
                    }
                    return performWorldContainerInspection(
                        client,
                        sw,
                        pos,
                        x,
                        y,
                        z,
                        finalRequestedSide,
                        includeNbt,
                        blockEntityMode,
                        dimension,
                        true
                    );
                }, 5);
            } catch (Exception e) {
                return ContainerInspectionSummary.notAccessible(
                    new Position3D(x, y, z),
                    dimension,
                    "Server container inspection failed: " + e.getMessage()
                );
            }
        }

        return performWorldContainerInspection(
            client,
            client.world,
            pos,
            x,
            y,
            z,
            finalRequestedSide,
            includeNbt,
            blockEntityMode,
            dimension,
            false
        );
    }

    private ContainerInspectionSummary performWorldContainerInspection(
        MinecraftClient client,
        World world,
        BlockPos pos,
        int x,
        int y,
        int z,
        Direction requestedSide,
        boolean includeNbt,
        boolean blockEntityMode,
        String dimension,
        boolean isServerWorld
    ) {
        BlockEntity be = world.getBlockEntity(pos);
        BlockState state = world.getBlockState(pos);
        String beType = (be != null) ? Registries.BLOCK_ENTITY_TYPE.getId(be.getType()).toString() : null;

        String nbtSnbt = null;
        String nbtJson = null;
        if (includeNbt && be != null) {
            try {
                NbtCompound nbt = be.createNbtWithIdentifyingData(world.getRegistryManager());
                if (nbt != null) {
                    nbtSnbt = nbt.toString();
                    nbtJson = FabricTransferCompat.nbtToJson(nbt);
                }
            } catch (Throwable t) {
                LOGGER.warning("[Perception] Failed to read BlockEntity NBT at " + pos + ": " + t.getMessage());
            }
        }

        Integer cookTime = null;
        Integer cookTimeTotal = null;
        Integer burnTime = null;
        Integer fuelTime = null;
        if (be instanceof AbstractFurnaceBlockEntity furnace) {
            try {
                for (java.lang.reflect.Field f : AbstractFurnaceBlockEntity.class.getDeclaredFields()) {
                    if (net.minecraft.screen.PropertyDelegate.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        var delegate = (net.minecraft.screen.PropertyDelegate) f.get(furnace);
                        if (delegate != null && delegate.size() >= 4) {
                            burnTime = delegate.get(0);
                            fuelTime = delegate.get(1);
                            cookTime = delegate.get(2);
                            cookTimeTotal = delegate.get(3);
                            break;
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }

        // 1. If explicit side requested, query Fabric Transfer API directly first
        if (requestedSide != null && isServerWorld) {
            FabricTransferCompat.TransferStorageResult transferRes =
                FabricTransferCompat.inspectItemStorage(world, pos, requestedSide, 65536);
            if (transferRes.found()) {
                return new ContainerInspectionSummary(
                    new Position3D(x, y, z),
                    beType != null ? beType : "fabric:item_storage",
                    transferRes.storageClass(),
                    transferRes.totalViews(),
                    transferRes.nonEmptySlots(),
                    cookTime,
                    cookTimeTotal,
                    burnTime,
                    fuelTime,
                    null,
                    null,
                    List.of(),
                    PerceptionMetadata.verified(dimension, "SERVER_TRANSFER_API"),
                    nbtSnbt,
                    nbtJson,
                    "FABRIC_TRANSFER_API",
                    transferRes.resolvedSide()
                );
            }
        }

        // 2. Try Vanilla Inventory (including double chests)
        Inventory inv = (be instanceof Inventory i) ? i : null;
        if (state.getBlock() instanceof ChestBlock chestBlock) {
            try {
                Inventory doubleInv = ChestBlock.getInventory(chestBlock, state, world, pos, true);
                if (doubleInv != null) {
                    inv = doubleInv;
                }
            } catch (Throwable ignored) {}
        }

        if (inv != null && inv.size() > 0 && requestedSide == null) {
            List<ContainerSlotSummary> slots = new ArrayList<>(inv.size());
            for (int i = 0; i < inv.size(); i++) {
                ItemStack stack = inv.getStack(i);
                if (stack != null && !stack.isEmpty()) {
                    slots.add(new ContainerSlotSummary(
                        i,
                        Registries.ITEM.getId(stack.getItem()).toString(),
                        stack.getCount(),
                        stack.getMaxCount(),
                        stack.getName().getString(),
                        List.of(),
                        Map.of()
                    ));
                } else {
                    slots.add(ContainerSlotSummary.empty(i));
                }
            }
            return new ContainerInspectionSummary(
                new Position3D(x, y, z),
                beType != null ? beType : "minecraft:container",
                inv.toString(),
                inv.size(),
                slots,
                cookTime,
                cookTimeTotal,
                burnTime,
                fuelTime,
                null,
                null,
                List.of(),
                PerceptionMetadata.verified(dimension, isServerWorld ? "SERVER_INTEGRATED" : "CLIENT_LOCAL"),
                nbtSnbt,
                nbtJson,
                "VANILLA_INVENTORY",
                null
            );
        }

        // 3. Fallback to Fabric Transfer API (ItemStorage.SIDED) for modded blocks (Tom's Storage, Drawers, etc.)
        if (isServerWorld) {
            FabricTransferCompat.TransferStorageResult transferRes =
                FabricTransferCompat.inspectItemStorage(world, pos, requestedSide, 65536);
            if (transferRes.found()) {
                return new ContainerInspectionSummary(
                    new Position3D(x, y, z),
                    beType != null ? beType : "fabric:item_storage",
                    transferRes.storageClass(),
                    transferRes.totalViews(),
                    transferRes.nonEmptySlots(),
                    cookTime,
                    cookTimeTotal,
                    burnTime,
                    fuelTime,
                    null,
                    null,
                    List.of(),
                    PerceptionMetadata.verified(dimension, "SERVER_TRANSFER_API"),
                    nbtSnbt,
                    nbtJson,
                    "FABRIC_TRANSFER_API",
                    transferRes.resolvedSide()
                );
            }
        }

        // 4. Empty vanilla inventory (size == 0) if no Transfer API storage took over
        if (inv != null) {
            return new ContainerInspectionSummary(
                new Position3D(x, y, z),
                beType != null ? beType : "minecraft:container",
                inv.toString(),
                inv.size(),
                List.of(),
                cookTime,
                cookTimeTotal,
                burnTime,
                fuelTime,
                null,
                null,
                List.of(),
                PerceptionMetadata.verified(dimension, isServerWorld ? "SERVER_INTEGRATED" : "CLIENT_LOCAL"),
                nbtSnbt,
                nbtJson,
                "VANILLA_INVENTORY",
                null
            );
        }

        // 5. Non-container BlockEntity (e.g., Beacon, Sign, Spawner) when inspectBlockEntity or include_nbt
        if ((blockEntityMode || includeNbt) && be != null) {
            return new ContainerInspectionSummary(
                new Position3D(x, y, z),
                beType != null ? beType : "minecraft:block_entity",
                beType,
                0,
                List.of(),
                cookTime,
                cookTimeTotal,
                burnTime,
                fuelTime,
                null,
                null,
                List.of(),
                PerceptionMetadata.verified(dimension, isServerWorld ? "SERVER_INTEGRATED" : "CLIENT_LOCAL"),
                nbtSnbt,
                nbtJson,
                "BLOCK_ENTITY_ONLY",
                null
            );
        }

        // 6. Open screen sync fallback for inspectContainer
        if (!blockEntityMode && client.player != null && client.player.currentScreenHandler != null && client.player.currentScreenHandler.syncId != 0) {
            List<ContainerSlotSummary> slots = new ArrayList<>();
            for (int i = 0; i < client.player.currentScreenHandler.slots.size(); i++) {
                Slot s = client.player.currentScreenHandler.getSlot(i);
                if (s != null && s.hasStack()) {
                    ItemStack stack = s.getStack();
                    slots.add(new ContainerSlotSummary(
                        i,
                        Registries.ITEM.getId(stack.getItem()).toString(),
                        stack.getCount(),
                        stack.getMaxCount(),
                        stack.getName().getString(),
                        List.of(),
                        Map.of()
                    ));
                }
            }
            return new ContainerInspectionSummary(
                new Position3D(x, y, z),
                beType != null ? beType : "open_screen_container",
                "Active Screen Container",
                slots.size(),
                slots,
                null, null, null, null, null, null, List.of(),
                PerceptionMetadata.verified(dimension, "CLIENT_SCREEN_SYNC"),
                nbtSnbt,
                nbtJson,
                "CLIENT_SCREEN_SYNC",
                null
            );
        }

        return ContainerInspectionSummary.notAccessible(
            new Position3D(x, y, z),
            dimension,
            blockEntityMode
                ? "No BlockEntity found at position."
                : "Container contents not accessible (neither Vanilla Inventory nor Fabric ItemStorage.SIDED)."
        );
    }

    @Override
    public PerceptionPayloads.EntityScanResponse scanEntities(PerceptionPayloads.EntityScanRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return new PerceptionPayloads.EntityScanResponse(
                0, List.of(), PerceptionMetadata.notLoaded(getDimension(), "Client world not loaded")
            );
        }

        double ox = request.originX() != null ? request.originX() : (client.player != null ? client.player.getX() : 0.0);
        double oy = request.originY() != null ? request.originY() : (client.player != null ? client.player.getY() : 0.0);
        double oz = request.originZ() != null ? request.originZ() : (client.player != null ? client.player.getZ() : 0.0);
        double r = request.radius() != null ? request.radius() : 32.0;
        int limit = request.limit() != null && request.limit() > 0 ? request.limit() : 64;

        List<EntityInspectionSummary> matched = new ArrayList<>();
        for (Entity e : client.world.getEntities()) {
            double dx = e.getX() - ox;
            double dy = e.getY() - oy;
            double dz = e.getZ() - oz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist <= r) {
                EntityInspectionSummary summary = convertEntityToSummary(e, client);
                if (request.category() != null && !request.category().equalsIgnoreCase(summary.category())) {
                    continue;
                }
                if (request.entityType() != null && !request.entityType().equalsIgnoreCase(summary.entityType())) {
                    continue;
                }
                matched.add(summary);
                if (matched.size() >= limit) break;
            }
        }

        return new PerceptionPayloads.EntityScanResponse(
            matched.size(), matched, PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public EntityInspectionSummary inspectEntity(String uuid) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null || uuid == null) {
            return null;
        }
        for (Entity e : client.world.getEntities()) {
            if (uuid.equals(e.getUuidAsString())) {
                return convertEntityToSummary(e, client);
            }
        }
        return null;
    }

    @Override
    public PerceptionPayloads.EntityTrackResponse trackEntity(PerceptionPayloads.EntityTrackRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null || request.uuid() == null) {
            return new PerceptionPayloads.EntityTrackResponse(
                request.uuid(), false, false, null, null, 0.0, null,
                PerceptionMetadata.error("World or UUID unavailable")
            );
        }

        EntityInspectionSummary ent = inspectEntity(request.uuid());
        if (ent == null) {
            return new PerceptionPayloads.EntityTrackResponse(
                request.uuid(), false, false, null, null, 0.0, null,
                PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
            );
        }

        double px = (client.player != null) ? client.player.getX() : 0.0;
        double py = (client.player != null) ? client.player.getY() : 0.0;
        double pz = (client.player != null) ? client.player.getZ() : 0.0;
        double dx = ent.position().x() - px;
        double dy = ent.position().y() - py;
        double dz = ent.position().z() - pz;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);

        return new PerceptionPayloads.EntityTrackResponse(
            request.uuid(), true, ent.isAlive(), ent.position(), ent.velocity(), dist, ent,
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public PerceptionPayloads.SpatialQueryResponse querySpatial(PerceptionPayloads.SpatialQueryRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return new PerceptionPayloads.SpatialQueryResponse(
                new Position3D(request.originX(), request.originY(), request.originZ()),
                request.radius(), 0, 0, 0, List.of(),
                PerceptionMetadata.notLoaded(getDimension(), "World not loaded")
            );
        }

        int r = request.radius();
        int solidCount = 0;
        int airCount = 0;
        int hazardCount = 0;
        List<NavigationNodeSummary> nodes = new ArrayList<>();

        for (int dx = -r; dx <= r; dx++) {
            for (int dz = -r; dz <= r; dz++) {
                int bx = request.originX() + dx;
                int bz = request.originZ() + dz;
                for (int dy = -1; dy <= 2; dy++) {
                    int by = request.originY() + dy;
                    BlockInspectionSummary b = inspectBlock(bx, by, bz);
                    if (b.solid()) solidCount++;
                    else if (b.air()) airCount++;
                    if (b.blockId().contains("lava") || b.blockId().contains("fire")) hazardCount++;
                }

                if (request.checkWalkable()) {
                    BlockInspectionSummary floor = inspectBlock(bx, request.originY() - 1, bz);
                    BlockInspectionSummary feet = inspectBlock(bx, request.originY(), bz);
                    BlockInspectionSummary head = inspectBlock(bx, request.originY() + 1, bz);
                    boolean walkable = floor.solid() && !feet.solid() && !head.solid();
                    nodes.add(new NavigationNodeSummary(
                        new Position3D(bx, request.originY(), bz),
                        walkable,
                        feet.blockId().contains("lava"),
                        feet.blockId().contains("lava") ? "LAVA" : "NONE",
                        floor.solid(),
                        2.0,
                        feet.blockId().contains("stairs"),
                        feet.blockId().contains("slab"),
                        false,
                        feet.blockId().contains("door") && "true".equals(feet.properties().get("open")),
                        feet.liquid()
                    ));
                }
            }
        }

        return new PerceptionPayloads.SpatialQueryResponse(
            new Position3D(request.originX(), request.originY(), request.originZ()),
            r, solidCount, airCount, hazardCount, nodes,
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public RaycastInspectionSummary queryRaycast(PerceptionPayloads.RaycastRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return RaycastInspectionSummary.miss(request.origin() != null ? request.origin() : new Position3D(0, 0, 0), 20.0, "unknown");
        }

        Vec3d startVec = (request.origin() != null) ?
            new Vec3d(request.origin().x(), request.origin().y(), request.origin().z()) :
            (client.player != null ? client.player.getEyePos() : Vec3d.ZERO);

        double maxDist = request.maxDistance() != null ? request.maxDistance() : 20.0;
        Vec3d dirVec;
        if (request.direction() != null) {
            dirVec = new Vec3d(request.direction().x(), request.direction().y(), request.direction().z()).normalize();
        } else if (client.player != null) {
            dirVec = client.player.getRotationVector().normalize();
        } else {
            dirVec = new Vec3d(0, 0, 1);
        }

        Vec3d endVec = startVec.add(dirVec.multiply(maxDist));

        // 1. Raycast entities
        if (Boolean.TRUE.equals(request.includeEntities()) || request.includeEntities() == null) {
            Box box = new Box(startVec, endVec).expand(1.0);
            double maxDistSq = maxDist * maxDist;
            for (Entity e : client.world.getOtherEntities(client.player, box, entity -> !entity.isSpectator() && entity.canHit())) {
                Box ebb = e.getBoundingBox().expand(e.getTargetingMargin());
                var optHit = ebb.raycast(startVec, endVec);
                if (optHit.isPresent()) {
                    Vec3d hit = optHit.get();
                    double d = startVec.distanceTo(hit);
                    if (d < maxDist) {
                        return new RaycastInspectionSummary(
                            "ENTITY", new Position3D(hit.x, hit.y, hit.z), d, "NORTH", null, null,
                            convertEntityToSummary(e, client), false, List.of(),
                            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
                        );
                    }
                }
            }
        }

        // 2. Raycast blocks
        RaycastContext.FluidHandling fluidHandling = Boolean.TRUE.equals(request.includeFluids()) ?
            RaycastContext.FluidHandling.ANY : RaycastContext.FluidHandling.NONE;
        RaycastContext ctx = new RaycastContext(startVec, endVec, RaycastContext.ShapeType.OUTLINE, fluidHandling, client.player != null ? client.player : null);
        BlockHitResult bhr = client.world.raycast(ctx);

        if (bhr != null && bhr.getType() == HitResult.Type.BLOCK) {
            BlockPos bp = bhr.getBlockPos();
            BlockInspectionSummary block = inspectBlock(bp.getX(), bp.getY(), bp.getZ());
            double dist = startVec.distanceTo(bhr.getPos());
            return new RaycastInspectionSummary(
                "BLOCK", new Position3D(bhr.getPos().x, bhr.getPos().y, bhr.getPos().z),
                dist, bhr.getSide().getName(), new Position3D(bp.getX(), bp.getY(), bp.getZ()),
                block, null, bhr.isInsideBlock(), List.of(),
                PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
            );
        }

        return RaycastInspectionSummary.miss(new Position3D(endVec.x, endVec.y, endVec.z), maxDist, getDimension());
    }

    @Override
    public PlayerPerceptionSummary getPlayerPerception() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return null;
        }
        ClientPlayerEntity p = client.player;
        Vec3d eye = p.getEyePos();
        Vec3d rotVec = p.getRotationVector();
        Position3D lookVec = new Position3D(rotVec.x, rotVec.y, rotVec.z);

        RaycastInspectionSummary crosshair = queryRaycast(new PerceptionPayloads.RaycastRequest(
            new Position3D(eye.x, eye.y, eye.z),
            lookVec,
            20.0, false, true
        ));

        Vec3d vel = p.getVelocity();
        double hSpeed = Math.sqrt(vel.x * vel.x + vel.z * vel.z);

        return new PlayerPerceptionSummary(
            new Position3D(p.getX(), p.getY(), p.getZ()),
            new Position3D(eye.x, eye.y, eye.z),
            new Position3D(eye.x, eye.y, eye.z),
            new Rotation2D(p.getYaw(), p.getPitch()),
            lookVec,
            p.getWidth(),
            p.getHeight(),
            4.5,
            3.0,
            p.isOnGround(),
            p.isTouchingWater(),
            p.isInLava(),
            p.isSubmergedInWater(),
            p.isClimbing(),
            p.isFallFlying(),
            p.isSwimming(),
            p.getAbilities().flying,
            p.horizontalCollision,
            p.verticalCollision,
            new Position3D(vel.x, vel.y, vel.z),
            hSpeed,
            vel.y,
            crosshair,
            List.of(),
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public NavigationPathSummary inspectNavigation(PerceptionPayloads.NavigationRequest request) {
        Position3D start = request.start();
        if (start == null) {
            MinecraftClient client = MinecraftClient.getInstance();
            if (client != null && client.player != null) {
                start = new Position3D(client.player.getX(), client.player.getY(), client.player.getZ());
            } else {
                start = new Position3D(0, 64, 0);
            }
        }
        Position3D dest = request.destination();
        if (dest == null) {
            return NavigationPathSummary.notFound(start, dest, getDimension(), "Destination is null");
        }

        List<Position3D> waypoints = new ArrayList<>();
        waypoints.add(start);

        double dx = dest.x() - start.x();
        double dz = dest.z() - start.z();
        double dist = Math.sqrt(dx * dx + dz * dz);
        int steps = Math.max(1, (int) Math.ceil(dist));
        for (int i = 1; i <= steps; i++) {
            double t = (double) i / steps;
            double wx = Math.round(start.x() + dx * t);
            double wz = Math.round(start.z() + dz * t);
            double wy = start.y();
            BlockInspectionSummary blk = inspectBlock((int) wx, (int) wy, (int) wz);
            if (blk.solid() && !blk.blockId().contains("stairs")) {
                wy += 1.0;
            }
            waypoints.add(new Position3D(wx, wy, wz));
        }

        return new NavigationPathSummary(
            start, dest, true, waypoints, List.of(), dist, false, false, false, waypoints.size(),
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public ObservationSnapshotSummary createObservationSnapshot(PerceptionPayloads.ObservationSnapshotRequest request) {
        String id = request.customId() != null ? request.customId() : "snapshot_" + System.currentTimeMillis();
        BoundingBoxSummary bb = new BoundingBoxSummary(request.minX(), request.minY(), request.minZ(), request.maxX(), request.maxY(), request.maxZ());

        PerceptionPayloads.RegionScanResponse scan = scanRegion(new PerceptionPayloads.RegionScanRequest(
            request.minX(), request.minY(), request.minZ(), request.maxX(), request.maxY(), request.maxZ(),
            false, null, 0, 4096
        ));

        PerceptionPayloads.EntityScanResponse entScan = scanEntities(new PerceptionPayloads.EntityScanRequest(
            (request.minX() + request.maxX()) / 2.0,
            (request.minY() + request.maxY()) / 2.0,
            (request.minZ() + request.maxZ()) / 2.0,
            64.0, null, null, 100
        ));

        String hash = "hash_" + scan.blocks().size() + "_" + entScan.entities().size();
        ObservationSnapshotSummary snap = new ObservationSnapshotSummary(
            id, System.currentTimeMillis(), getDimension(), bb, scan.blocks().size(), entScan.entities().size(),
            scan.blocks(), entScan.entities(), hash, PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
        liveSnapshots.put(id, snap);
        return snap;
    }

    @Override
    public ObservationDiffSummary diffObservationSnapshots(PerceptionPayloads.ObservationDiffRequest request) {
        ObservationSnapshotSummary base = request.baseSnapshotId() != null ? liveSnapshots.get(request.baseSnapshotId()) : null;
        ObservationSnapshotSummary target = request.targetSnapshotId() != null ? liveSnapshots.get(request.targetSnapshotId()) : null;

        if (base == null) {
            return new ObservationDiffSummary(
                request.baseSnapshotId(), request.targetSnapshotId(), System.currentTimeMillis(),
                0, 0, 0, List.of(), 0, 0, List.of(),
                PerceptionMetadata.error("Base snapshot not found: " + request.baseSnapshotId())
            );
        }

        List<BlockInspectionSummary> changedBlocks = new ArrayList<>();
        Map<String, BlockInspectionSummary> baseMap = new HashMap<>();
        for (BlockInspectionSummary b : base.blocks()) {
            baseMap.put(b.position().x() + ":" + b.position().y() + ":" + b.position().z(), b);
        }

        List<BlockInspectionSummary> targetBlocks = (target != null) ? target.blocks() :
            scanRegion(new PerceptionPayloads.RegionScanRequest(
                (int) base.boundingBox().minX(), (int) base.boundingBox().minY(), (int) base.boundingBox().minZ(),
                (int) base.boundingBox().maxX(), (int) base.boundingBox().maxY(), (int) base.boundingBox().maxZ(),
                false, null, 0, 4096
            )).blocks();

        int added = 0;
        int modified = 0;
        for (BlockInspectionSummary tb : targetBlocks) {
            String key = tb.position().x() + ":" + tb.position().y() + ":" + tb.position().z();
            BlockInspectionSummary bb = baseMap.remove(key);
            if (bb == null) {
                added++;
                changedBlocks.add(tb);
            } else if (!bb.blockId().equals(tb.blockId()) || !bb.properties().equals(tb.properties())) {
                modified++;
                changedBlocks.add(tb);
            }
        }
        int removed = baseMap.size();

        return new ObservationDiffSummary(
            base.snapshotId(), (target != null ? target.snapshotId() : "CURRENT_WORLD"),
            System.currentTimeMillis(),
            added, removed, modified, changedBlocks,
            0, 0, List.of(),
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    // Bridge 4.0 Live Diagnostics & Instrumentation Implementations
    @Override
    public DiagnosticsPayloads.EventsQueryResponse queryEvents(DiagnosticsPayloads.EventsQueryRequest request) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        if (mod != null && mod.getDiagnosticsController() != null) {
            return mod.getDiagnosticsController().queryEvents(request, getDimension());
        }
        return new DiagnosticsPayloads.EventsQueryResponse(0, List.of(), PerceptionMetadata.notLoaded(getDimension(), "Diagnostics not initialized"));
    }

    @Override
    public DiagnosticsPayloads.PacketTraceResponse queryPackets(String direction, String typeFilter, Integer limit) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        if (mod != null && mod.getDiagnosticsController() != null) {
            return mod.getDiagnosticsController().queryPackets(direction, typeFilter, limit, getDimension());
        }
        return new DiagnosticsPayloads.PacketTraceResponse(false, 0, List.of(), PerceptionMetadata.notLoaded(getDimension(), "Diagnostics not initialized"));
    }

    @Override
    public DiagnosticsPayloads.PacketTraceConfig setPacketTracingEnabled(boolean enabled) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        if (mod != null && mod.getDiagnosticsController() != null) {
            return mod.getDiagnosticsController().setPacketTracingEnabled(enabled, getDimension());
        }
        return new DiagnosticsPayloads.PacketTraceConfig(enabled, PerceptionMetadata.notLoaded(getDimension(), "Diagnostics not initialized"));
    }

    @Override
    public DiagnosticsPayloads.TickDiagnosticsResponse getTickDiagnostics(Integer sampleCount) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        if (mod != null && mod.getDiagnosticsController() != null) {
            return mod.getDiagnosticsController().getTickDiagnostics(sampleCount, getDimension());
        }
        return new DiagnosticsPayloads.TickDiagnosticsResponse(null, new TickInspector.TickStats(0,0,0,0,20,0,0), List.of(), PerceptionMetadata.notLoaded(getDimension(), "Diagnostics not initialized"));
    }

    @Override
    public ItemStackInspectionSummary inspectItemStack(InspectionPayloads.ItemInspectRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) {
            return ItemStackInspectionSummary.empty(PerceptionMetadata.notLoaded(getDimension(), "Player not loaded"));
        }
        net.minecraft.item.ItemStack stack = net.minecraft.item.ItemStack.EMPTY;
        String slotName = request != null && request.targetSlot() != null ? request.targetSlot().toUpperCase() : "MAIN_HAND";
        if ("OFF_HAND".equals(slotName)) {
            stack = client.player.getOffHandStack();
        } else if (slotName.matches("\\d+")) {
            int slotIdx = Integer.parseInt(slotName);
            if (slotIdx >= 0 && slotIdx < client.player.getInventory().size()) {
                stack = client.player.getInventory().getStack(slotIdx);
            }
        } else {
            stack = client.player.getMainHandStack();
        }

        if (stack == null || stack.isEmpty()) {
            return ItemStackInspectionSummary.empty(PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL"));
        }

        String itemId = Registries.ITEM.getId(stack.getItem()).toString();
        int count = stack.getCount();
        int maxCount = stack.getMaxCount();
        int damage = stack.getDamage();
        int maxDamage = stack.getMaxDamage();
        String customName = stack.contains(net.minecraft.component.DataComponentTypes.CUSTOM_NAME) ? stack.getName().getString() : null;

        List<DataComponentSummary> comps = new ArrayList<>();
        try {
            for (net.minecraft.component.Component<?> c : stack.getComponents()) {
                String compId = Registries.DATA_COMPONENT_TYPE.getId(c.type()).toString();
                String valStr = c.value() != null ? c.value().toString() : "";
                comps.add(DataComponentSummary.of(compId, valStr, Map.of()));
            }
        } catch (Throwable ignored) {}

        Map<String, Integer> enchMap = new HashMap<>();
        try {
            net.minecraft.component.type.ItemEnchantmentsComponent enchComp = stack.get(net.minecraft.component.DataComponentTypes.ENCHANTMENTS);
            if (enchComp != null) {
                for (var entry : enchComp.getEnchantments()) {
                    enchMap.put(entry.getIdAsString(), enchComp.getLevel(entry));
                }
            }
        } catch (Throwable ignored) {}

        String customDataStr = null;
        try {
            net.minecraft.component.type.NbtComponent nbtComp = stack.get(net.minecraft.component.DataComponentTypes.CUSTOM_DATA);
            if (nbtComp != null) {
                customDataStr = nbtComp.copyNbt().toString();
            }
        } catch (Throwable ignored) {}

        boolean unbreakable = stack.contains(net.minecraft.component.DataComponentTypes.UNBREAKABLE);
        String rarity = stack.getRarity().name();
        boolean isFood = stack.contains(net.minecraft.component.DataComponentTypes.FOOD);

        return new ItemStackInspectionSummary(
            itemId, count, maxCount, damage, maxDamage, customName, List.of(), unbreakable,
            comps, List.of(), enchMap, customDataStr, rarity, isFood,
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public ItemStackDiffSummary diffItemStacks(InspectionPayloads.ItemDiffRequest request) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        InspectionController ic = mod != null ? mod.getInspectionController() : new InspectionController();
        ItemStackInspectionSummary a = request != null && request.baseItem() != null ? request.baseItem() : inspectItemStack(null);
        ItemStackInspectionSummary b = request != null && request.targetItem() != null ? request.targetItem() : inspectItemStack(null);
        return ic.diffItemStacks(a, b, getDimension());
    }

    @Override
    public RegistryInspectionResponse queryRegistry(InspectionPayloads.RegistryQueryRequest request) {
        String regId = request != null && request.registryId() != null ? request.registryId() : "minecraft:block";
        List<RegistryEntrySummary> entries = new ArrayList<>();

        if ("minecraft:item".equalsIgnoreCase(regId)) {
            for (net.minecraft.util.Identifier id : Registries.ITEM.getIds()) {
                entries.add(RegistryEntrySummary.of(regId, id.toString(), id.getNamespace(), false, List.of()));
            }
        } else if ("minecraft:entity_type".equalsIgnoreCase(regId)) {
            for (net.minecraft.util.Identifier id : Registries.ENTITY_TYPE.getIds()) {
                entries.add(RegistryEntrySummary.of(regId, id.toString(), id.getNamespace(), false, List.of()));
            }
        } else if ("minecraft:block_entity_type".equalsIgnoreCase(regId)) {
            for (net.minecraft.util.Identifier id : Registries.BLOCK_ENTITY_TYPE.getIds()) {
                entries.add(RegistryEntrySummary.of(regId, id.toString(), id.getNamespace(), false, List.of()));
            }
        } else if ("minecraft:status_effect".equalsIgnoreCase(regId)) {
            for (net.minecraft.util.Identifier id : Registries.STATUS_EFFECT.getIds()) {
                entries.add(RegistryEntrySummary.of(regId, id.toString(), id.getNamespace(), false, List.of()));
            }
        } else {
            for (net.minecraft.util.Identifier id : Registries.BLOCK.getIds()) {
                entries.add(RegistryEntrySummary.of("minecraft:block", id.toString(), id.getNamespace(), false, List.of()));
            }
        }

        String nsFilter = request != null ? request.namespaceFilter() : null;
        String sFilter = request != null ? request.searchFilter() : null;
        List<RegistryEntrySummary> filtered = new ArrayList<>();
        for (RegistryEntrySummary e : entries) {
            if (nsFilter != null && !nsFilter.isBlank() && !e.namespace().equalsIgnoreCase(nsFilter)) continue;
            if (sFilter != null && !sFilter.isBlank() && !e.entryId().toLowerCase().contains(sFilter.toLowerCase())) continue;
            filtered.add(e);
        }

        int offset = (request != null && request.offset() != null) ? Math.max(0, request.offset()) : 0;
        int limit = (request != null && request.limit() != null && request.limit() > 0) ? request.limit() : 50;
        int toIndex = Math.min(filtered.size(), offset + limit);
        List<RegistryEntrySummary> paged = (offset < filtered.size()) ? filtered.subList(offset, toIndex) : List.of();
        boolean hasMore = toIndex < filtered.size();

        return RegistryInspectionResponse.of(regId, filtered.size(), offset, limit, hasMore, paged,
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL"));
    }

    @Override
    public TagInspectionResponse queryTag(InspectionPayloads.TagQueryRequest request) {
        String regId = request != null && request.registryId() != null ? request.registryId() : "minecraft:block";
        String tagId = request != null && request.tagId() != null ? request.tagId() : "minecraft:mineable/axe";
        List<String> list = new ArrayList<>();
        try {
            net.minecraft.registry.tag.TagKey<Block> blockTagKey = net.minecraft.registry.tag.TagKey.of(
                net.minecraft.registry.RegistryKeys.BLOCK, net.minecraft.util.Identifier.tryParse(tagId)
            );
            for (var entry : Registries.BLOCK.iterateEntries(blockTagKey)) {
                list.add(Registries.BLOCK.getId(entry.value()).toString());
            }
        } catch (Throwable ignored) {}
        return TagInspectionResponse.of(regId, tagId, list, PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL"));
    }

    @Override
    public ModInteractionReport beginModTrace(String traceId, String actionName, String heldItem, String targetBlock) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        long tick = MinecraftClient.getInstance().world != null ? MinecraftClient.getInstance().world.getTime() : 0;
        if (mod != null && mod.getModTracer() != null) {
            mod.getModTracer().beginTrace(traceId, actionName, heldItem, targetBlock, tick);
        }
        return ModInteractionReport.of(
            traceId != null ? traceId : "trace_init", actionName != null ? actionName : "ACTION",
            tick, tick, 0.0, targetBlock, heldItem, List.of(), List.of(), List.of(), List.of("minecraft"),
            "Tracing armed", "ARMED", PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public ModInteractionReport endModTrace(String traceId, List<String> worldChanges, List<String> toolTags) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        long tick = MinecraftClient.getInstance().world != null ? MinecraftClient.getInstance().world.getTime() : 0;
        if (mod != null && mod.getModTracer() != null) {
            return mod.getModTracer().endTrace(traceId, tick, worldChanges, toolTags, getDimension());
        }
        return ModInteractionReport.of(
            traceId, "UNKNOWN", tick, tick, 0.0, null, null, List.of(), List.of(), List.of(), List.of(),
            "No active tracer", "UNVERIFIED", PerceptionMetadata.notLoaded(getDimension(), "Tracer not available")
        );
    }

    @Override
    public TestFixturePayloads.TestFixtureResult setupTestFixture(TestFixturePayloads.TestFixtureSetupRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        String fId = request != null && request.fixtureId() != null ? request.fixtureId() : "fix_" + System.currentTimeMillis();
        List<Position3D> blocks = new ArrayList<>();
        if (client != null && client.player != null) {
            if (request != null && request.playerHealth() != null) {
                client.player.setHealth(request.playerHealth().floatValue());
            }
            if (request != null && request.playerHunger() != null) {
                client.player.getHungerManager().setFoodLevel(request.playerHunger());
            }
        }
        return new TestFixturePayloads.TestFixtureResult(
            fId, true, "Live fixture initialized", List.of(), blocks,
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public TestFixturePayloads.TestFixtureResult cleanupTestFixture(TestFixturePayloads.TestFixtureCleanupRequest request) {
        String fId = request != null && request.fixtureId() != null ? request.fixtureId() : "default";
        return new TestFixturePayloads.TestFixtureResult(
            fId, true, "Live fixture cleaned up", List.of(), List.of(),
            PerceptionMetadata.verified(getDimension(), "CLIENT_LOCAL")
        );
    }

    @Override
    public AssertionPayloads.AssertionResult evaluateAssertion(AssertionPayloads.AssertionRequest request) {
        MinecraftClient client = MinecraftClient.getInstance();
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        TestHarnessController harness = mod != null ? mod.getTestHarness() : new TestHarnessController();
        long tick = client != null && client.world != null ? client.world.getTime() : 0;
        String actual = "unknown";
        if (client != null && client.player != null) {
            String tgt = request != null && request.target() != null ? request.target().toLowerCase().trim() : "";
            if ("health".equals(tgt) || "player.health".equals(tgt)) {
                actual = String.valueOf(client.player.getHealth());
            } else if ("hunger".equals(tgt) || "player.hunger".equals(tgt)) {
                actual = String.valueOf(client.player.getHungerManager().getFoodLevel());
            } else if ("held_item".equals(tgt) || "player.held_item".equals(tgt)) {
                actual = Registries.ITEM.getId(client.player.getMainHandStack().getItem()).toString();
            }
        }
        return harness.evaluateAssertion(request, actual, tick, getDimension());
    }

    @Override
    public TemporalStateSnapshot captureTemporalSnapshot(String snapshotId) {
        MinecraftClient client = MinecraftClient.getInstance();
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        long tick = client != null && client.world != null ? client.world.getTime() : 0;
        String sId = snapshotId != null ? snapshotId : "live_snap_" + tick + "_" + System.currentTimeMillis();
        PlayerPerceptionSummary p = getPlayerPerception();
        List<ContainerSlotSummary> invSlots = new ArrayList<>();
        if (client != null && client.player != null) {
            for (int i = 0; i < client.player.getInventory().size(); i++) {
                var st = client.player.getInventory().getStack(i);
                if (st != null && !st.isEmpty()) {
                    invSlots.add(new ContainerSlotSummary(
                        i, Registries.ITEM.getId(st.getItem()).toString(), st.getCount(), st.getMaxCount(),
                        st.getName().getString(), List.of(), Map.of()
                    ));
                }
            }
        }
        TemporalStateSnapshot snap = TemporalStateSnapshot.of(
            sId, tick, p, invSlots, List.of(),
            client != null && client.currentScreen != null ? client.currentScreen.getTitle().getString() : null,
            Map.of(), getDimension()
        );
        if (mod != null && mod.getTemporalManager() != null) {
            mod.getTemporalManager().record(snap);
        }
        return snap;
    }

    @Override
    public TemporalHistoryResponse getTemporalHistory(Long sinceTick, Integer limit) {
        net.engineeringbridge.MinecraftBridgeMod mod = net.engineeringbridge.MinecraftBridgeMod.getInstance();
        if (mod != null && mod.getTemporalManager() != null) {
            return mod.getTemporalManager().getTimeline(sinceTick, limit, getDimension());
        }
        return new TemporalHistoryResponse("empty", 0, 0, 0, List.of(), List.of(), PerceptionMetadata.notLoaded(getDimension(), "Temporal manager not initialized"));
    }

    @Override
    public StudioPayloads.ShaderStatusSummary getStudioShaderStatus() {
        return shaderDriver.getShaderStatus();
    }

    @Override
    public StudioPayloads.ShaderReloadResult reloadStudioShader(
        String packName,
        Boolean enabled,
        Map<String, String> optionOverrides,
        boolean resetOptions
    ) {
        return shaderDriver.reloadShader(packName, enabled, optionOverrides, resetOptions);
    }

    @Override
    public StudioPayloads.PacksListSummary listStudioPacks() {
        return packDriver.listPacks();
    }

    @Override
    public StudioPayloads.PackReloadResult applyStudioResourcePacks(
        List<String> enablePacks,
        List<String> disablePacks,
        boolean reload
    ) {
        return packDriver.applyResourcePacks(enablePacks, disablePacks, reload);
    }

    @Override
    public StudioPayloads.PackReloadResult reloadStudioDataPacks(
        List<String> enablePacks,
        List<String> disablePacks
    ) {
        return packDriver.reloadDataPacks(enablePacks, disablePacks);
    }
}
