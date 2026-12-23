package net.engineeringbridge;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.engineeringbridge.benchmark.BenchmarkSessionManager;
import net.engineeringbridge.config.GraphicsController;
import net.engineeringbridge.profiler.JfrController;
import net.engineeringbridge.server.BridgeHttpServer;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

public class MinecraftBridgeMod implements ClientModInitializer {
    public static final String MOD_ID = "minecraft_bridge";
    public static final Logger LOGGER = Logger.getLogger("MinecraftEngineeringBridge");

    private static MinecraftBridgeMod instance;
    private final FrametimeRingBuffer ringBuffer = new FrametimeRingBuffer();
    private final LogRingBuffer logBuffer = new LogRingBuffer();
    private final BenchmarkSessionManager sessionManager = new BenchmarkSessionManager();
    private final GraphicsController graphicsController = new GraphicsController();
    private final net.engineeringbridge.world.WorldController worldController = new net.engineeringbridge.world.WorldController();
    private final net.engineeringbridge.gameplay.GameplayController gameplayController = new net.engineeringbridge.gameplay.GameplayController();
    private final net.engineeringbridge.telemetry.ChatRingBuffer chatBuffer = new net.engineeringbridge.telemetry.ChatRingBuffer();
    private final net.engineeringbridge.diagnostics.DiagnosticsController diagnosticsController = new net.engineeringbridge.diagnostics.DiagnosticsController();
    private final net.engineeringbridge.inspection.InspectionController inspectionController = new net.engineeringbridge.inspection.InspectionController();
    private final net.engineeringbridge.tracer.ModInteractionTracer modTracer = new net.engineeringbridge.tracer.ModInteractionTracer(diagnosticsController.getEventBuffer());
    private final net.engineeringbridge.testing.TestHarnessController testHarness = new net.engineeringbridge.testing.TestHarnessController();
    private final net.engineeringbridge.snapshot.TemporalSnapshotManager temporalManager = new net.engineeringbridge.snapshot.TemporalSnapshotManager();
    private JfrController jfrController;
    private BridgeHttpServer httpServer;
    private String sessionToken;

    public net.engineeringbridge.telemetry.ChatRingBuffer getChatBuffer() {
        return chatBuffer;
    }

    public net.engineeringbridge.diagnostics.DiagnosticsController getDiagnosticsController() {
        return diagnosticsController;
    }

    public net.engineeringbridge.inspection.InspectionController getInspectionController() {
        return inspectionController;
    }

    public net.engineeringbridge.tracer.ModInteractionTracer getModTracer() {
        return modTracer;
    }

    public net.engineeringbridge.testing.TestHarnessController getTestHarness() {
        return testHarness;
    }

    public net.engineeringbridge.snapshot.TemporalSnapshotManager getTemporalManager() {
        return temporalManager;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        logBuffer.log("INFO", "Initializing Minecraft Engineering Bridge v1.0.0");
        LOGGER.info("=================================================");
        LOGGER.info(" Initializing Minecraft Engineering Bridge v1.0.0");
        LOGGER.info("=================================================");

        // Register Fabric Client Chat and Game message listeners
        try {
            net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT.register((message, signedMessage, sender, params, receptionTimestamp) -> {
                if (message != null) {
                    String senderName = sender != null ? sender.getName() : null;
                    chatBuffer.addMessage("CHAT", senderName, message.getString());
                }
            });
            net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
                if (message != null) {
                    chatBuffer.addMessage(overlay ? "OVERLAY" : "SYSTEM", null, message.getString());
                }
            });
            LOGGER.info("[Bridge] ClientReceiveMessageEvents listeners registered successfully.");
        } catch (Throwable t) {
            LOGGER.warning("[Bridge] Could not initialize ClientReceiveMessageEvents: " + t.getMessage());
        }

        // Hook Client Tick for Tick & Lifecycle Inspector
        try {
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
                if (client != null && client.world != null) {
                    long tick = client.world.getTime();
                    double mspt = 20.0;
                    if (client.getServer() != null) {
                        mspt = client.getServer().getAverageTickTime();
                    }
                    int entCount = client.world.getRegularEntityCount();
                    diagnosticsController.getTickInspector().recordTick(
                        net.engineeringbridge.diagnostics.TickTelemetryRecord.of(
                            tick, tick, 5.0, mspt, entCount, 0, 0, java.util.Map.of(), java.util.Map.of()
                        )
                    );
                }
            });
            LOGGER.info("[Bridge] ClientTickEvents.END_CLIENT_TICK registered.");
        } catch (Throwable t) {
            LOGGER.warning("[Bridge] Could not register ClientTickEvents: " + t.getMessage());
        }

        // Hook Player Actions for Event Inspector
        try {
            net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
                try {
                    String blockId = net.minecraft.registry.Registries.BLOCK.getId(world.getBlockState(pos).getBlock()).toString();
                    long tick = world.getTime();
                    diagnosticsController.getEventBuffer().add(
                        net.engineeringbridge.diagnostics.BridgeEventRecord.of(
                            diagnosticsController.getEventBuffer().nextEventId(),
                            tick, "BLOCK_ATTACK", java.util.List.of(blockId),
                            new net.engineeringbridge.gameplay.Position3D(pos.getX(), pos.getY(), pos.getZ()),
                            java.util.Map.of("hand", hand.name()), null
                        )
                    );
                } catch (Throwable ignored) {}
                return net.minecraft.util.ActionResult.PASS;
            });
            net.fabricmc.fabric.api.event.player.UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
                try {
                    var pos = hitResult.getBlockPos();
                    String blockId = net.minecraft.registry.Registries.BLOCK.getId(world.getBlockState(pos).getBlock()).toString();
                    long tick = world.getTime();
                    diagnosticsController.getEventBuffer().add(
                        net.engineeringbridge.diagnostics.BridgeEventRecord.of(
                            diagnosticsController.getEventBuffer().nextEventId(),
                            tick, "BLOCK_USE", java.util.List.of(blockId),
                            new net.engineeringbridge.gameplay.Position3D(pos.getX(), pos.getY(), pos.getZ()),
                            java.util.Map.of("side", hitResult.getSide().getName()), null
                        )
                    );
                } catch (Throwable ignored) {}
                return net.minecraft.util.ActionResult.PASS;
            });
            net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
                try {
                    String entId = net.minecraft.registry.Registries.ENTITY_TYPE.getId(entity.getType()).toString();
                    long tick = world.getTime();
                    diagnosticsController.getEventBuffer().add(
                        net.engineeringbridge.diagnostics.BridgeEventRecord.of(
                            diagnosticsController.getEventBuffer().nextEventId(),
                            tick, "ENTITY_ATTACK", java.util.List.of(entId),
                            new net.engineeringbridge.gameplay.Position3D(entity.getX(), entity.getY(), entity.getZ()),
                            java.util.Map.of("uuid", entity.getUuidAsString()), null
                        )
                    );
                } catch (Throwable ignored) {}
                return net.minecraft.util.ActionResult.PASS;
            });
            LOGGER.info("[Bridge] Player Action Callbacks registered successfully.");
        } catch (Throwable t) {
            LOGGER.warning("[Bridge] Could not register action callbacks: " + t.getMessage());
        }

        int port = 28888;
        this.sessionToken = initializeSessionToken();

        Path jfrDir = Paths.get("./bridge_jfr_dumps");
        try {
            if (FabricLoader.getInstance() != null) {
                jfrDir = FabricLoader.getInstance().getGameDir().resolve("bridge_jfr_dumps");
            }
        } catch (Exception ignored) {}
        this.jfrController = new JfrController(jfrDir);

        this.httpServer = new BridgeHttpServer(
            port,
            sessionToken,
            ringBuffer,
            logBuffer,
            sessionManager,
            graphicsController,
            jfrController,
            worldController,
            gameplayController
        );

        try {
            this.httpServer.start();
            logBuffer.log("INFO", "HTTP Server bound to 127.0.0.1:" + port);
            LOGGER.info("[Bridge] HTTP Server successfully bound to 127.0.0.1:" + port);
        } catch (IOException e) {
            logBuffer.log("ERROR", "Failed to start HTTP server on port " + port + ": " + e.getMessage());
            LOGGER.log(Level.SEVERE, "[Bridge] Failed to start embedded HTTP server on port " + port, e);
        }

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (httpServer != null) {
                httpServer.stop();
            }
        }, "Bridge-Shutdown-Hook"));
    }

    private String initializeSessionToken() {
        String token = UUID.randomUUID().toString();
        try {
            Path configDir = FabricLoader.getInstance().getConfigDir();
            Path tokenFile = configDir.resolve(".bridge_token");
            Files.writeString(tokenFile, token);
            tokenFile.toFile().deleteOnExit();
            logBuffer.log("INFO", "Session token written to .bridge_token");
            LOGGER.info("[Bridge] Session token generated and persisted to .bridge_token");
        } catch (Exception e) {
            logBuffer.log("WARNING", "Could not persist session token file: " + e.getMessage());
            LOGGER.warning("[Bridge] Could not persist session token file: " + e.getMessage());
        }
        return token;
    }

    public static MinecraftBridgeMod getInstance() {
        return instance;
    }

    public FrametimeRingBuffer getRingBuffer() {
        return ringBuffer;
    }

    public LogRingBuffer getLogBuffer() {
        return logBuffer;
    }

    public BenchmarkSessionManager getSessionManager() {
        return sessionManager;
    }

    public GraphicsController getGraphicsController() {
        return graphicsController;
    }

    public JfrController getJfrController() {
        return jfrController;
    }

    public net.engineeringbridge.world.WorldController getWorldController() {
        return worldController;
    }

    public net.engineeringbridge.gameplay.GameplayController getGameplayController() {
        return gameplayController;
    }

    public BridgeHttpServer getHttpServer() {
        return httpServer;
    }

    public String getSessionToken() {
        return sessionToken;
    }
}
