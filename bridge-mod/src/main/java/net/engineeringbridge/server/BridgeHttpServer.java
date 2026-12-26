package net.engineeringbridge.server;

import com.sun.net.httpserver.HttpContext;
import com.sun.net.httpserver.HttpServer;
import net.engineeringbridge.benchmark.BenchmarkSessionManager;
import net.engineeringbridge.config.GraphicsController;
import net.engineeringbridge.gameplay.GameplayController;
import net.engineeringbridge.profiler.JfrController;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;
import net.engineeringbridge.world.WorldController;
import net.engineeringbridge.world.perception.WorldPerceptionController;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

public class BridgeHttpServer {
    private static final Logger LOGGER = Logger.getLogger("MinecraftBridgeHttpServer");
    private final int port;
    private final String sessionToken;
    private final FrametimeRingBuffer ringBuffer;
    private final LogRingBuffer logBuffer;
    private final BenchmarkSessionManager sessionManager;
    private final GraphicsController graphicsController;
    private final JfrController jfrController;
    private final WorldController worldController;
    private final GameplayController gameplayController;
    private final WorldPerceptionController perceptionController;
    private HttpServer server;

    public BridgeHttpServer(int port, String sessionToken, FrametimeRingBuffer ringBuffer) {
        this(port, sessionToken, ringBuffer, new LogRingBuffer(), new BenchmarkSessionManager(), new GraphicsController(), new JfrController(Paths.get("./bridge_jfr_dumps")), new WorldController(), new GameplayController());
    }

    public BridgeHttpServer(int port, String sessionToken, FrametimeRingBuffer ringBuffer, LogRingBuffer logBuffer) {
        this(port, sessionToken, ringBuffer, logBuffer, new BenchmarkSessionManager(), new GraphicsController(), new JfrController(Paths.get("./bridge_jfr_dumps")), new WorldController(), new GameplayController());
    }

    public BridgeHttpServer(
        int port,
        String sessionToken,
        FrametimeRingBuffer ringBuffer,
        LogRingBuffer logBuffer,
        BenchmarkSessionManager sessionManager
    ) {
        this(port, sessionToken, ringBuffer, logBuffer, sessionManager, new GraphicsController(), new JfrController(Paths.get("./bridge_jfr_dumps")), new WorldController(), new GameplayController());
    }

    public BridgeHttpServer(
        int port,
        String sessionToken,
        FrametimeRingBuffer ringBuffer,
        LogRingBuffer logBuffer,
        BenchmarkSessionManager sessionManager,
        GraphicsController graphicsController
    ) {
        this(port, sessionToken, ringBuffer, logBuffer, sessionManager, graphicsController, new JfrController(Paths.get("./bridge_jfr_dumps")), new WorldController(), new GameplayController());
    }

    public BridgeHttpServer(
        int port,
        String sessionToken,
        FrametimeRingBuffer ringBuffer,
        LogRingBuffer logBuffer,
        BenchmarkSessionManager sessionManager,
        GraphicsController graphicsController,
        JfrController jfrController
    ) {
        this(port, sessionToken, ringBuffer, logBuffer, sessionManager, graphicsController, jfrController, new WorldController(), new GameplayController());
    }

    public BridgeHttpServer(
        int port,
        String sessionToken,
        FrametimeRingBuffer ringBuffer,
        LogRingBuffer logBuffer,
        BenchmarkSessionManager sessionManager,
        GraphicsController graphicsController,
        JfrController jfrController,
        WorldController worldController
    ) {
        this(port, sessionToken, ringBuffer, logBuffer, sessionManager, graphicsController, jfrController, worldController, new GameplayController());
    }

    public BridgeHttpServer(
        int port,
        String sessionToken,
        FrametimeRingBuffer ringBuffer,
        LogRingBuffer logBuffer,
        BenchmarkSessionManager sessionManager,
        GraphicsController graphicsController,
        JfrController jfrController,
        WorldController worldController,
        GameplayController gameplayController
    ) {
        this(port, sessionToken, ringBuffer, logBuffer, sessionManager, graphicsController, jfrController, worldController, gameplayController, new WorldPerceptionController());
    }

    public BridgeHttpServer(
        int port,
        String sessionToken,
        FrametimeRingBuffer ringBuffer,
        LogRingBuffer logBuffer,
        BenchmarkSessionManager sessionManager,
        GraphicsController graphicsController,
        JfrController jfrController,
        WorldController worldController,
        GameplayController gameplayController,
        WorldPerceptionController perceptionController
    ) {
        this.port = port;
        this.sessionToken = sessionToken;
        this.ringBuffer = ringBuffer;
        this.logBuffer = logBuffer;
        this.sessionManager = sessionManager;
        this.graphicsController = graphicsController;
        this.jfrController = jfrController;
        this.worldController = (worldController != null) ? worldController : new WorldController();
        this.gameplayController = (gameplayController != null) ? gameplayController : new GameplayController();
        this.perceptionController = (perceptionController != null) ? perceptionController : new WorldPerceptionController();
    }

    public synchronized void start() throws IOException {
        if (server != null) {
            return;
        }

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.setExecutor(Executors.newCachedThreadPool(r -> {
            Thread t = new Thread(r, "Bridge-HTTP-Worker");
            t.setDaemon(true);
            return t;
        }));

        SecurityFilter securityFilter = new SecurityFilter(sessionToken);

        HttpContext healthContext = server.createContext("/api/v1/health", new HealthHandler("5.1.0"));
        healthContext.getFilters().add(securityFilter);

        HttpContext statusContext = server.createContext("/api/v1/status", new StatusHandler(port, ringBuffer, logBuffer, graphicsController, worldController));
        statusContext.getFilters().add(securityFilter);

        HttpContext modsContext = server.createContext("/api/v1/mods", new ModsHandler());
        modsContext.getFilters().add(securityFilter);

        HttpContext frametimesContext = server.createContext("/api/v1/telemetry/frametimes", new FrametimesHandler(ringBuffer));
        frametimesContext.getFilters().add(securityFilter);

        HttpContext benchmarkContext = server.createContext("/api/v1/benchmark/session", new BenchmarkHandler(sessionManager, ringBuffer));
        benchmarkContext.getFilters().add(securityFilter);

        GraphicsConfigHandler configHandler = new GraphicsConfigHandler(graphicsController);
        server.createContext("/api/v1/config/graphics", configHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/config/rollback", configHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/config/snapshots", configHandler).getFilters().add(securityFilter);

        ProfilerHandler profilerHandler = new ProfilerHandler(jfrController);
        server.createContext("/api/v1/profiler/jfr", profilerHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/threads", profilerHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/gc", profilerHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/spark", profilerHandler).getFilters().add(securityFilter);

        WorldHandler worldHandler = new WorldHandler(worldController);
        server.createContext("/api/v1/worlds", worldHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/join", worldHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/leave", worldHandler).getFilters().add(securityFilter);

        GameplayHandler gameplayHandler = new GameplayHandler(gameplayController);
        server.createContext("/api/v1/gameplay/state", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/inventory", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/inventory/equip", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/inventory/give", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/give", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/damage", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/health", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/look", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/input", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/action", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/command", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/commands/batch", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/screenshot", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/stop", gameplayHandler).getFilters().add(securityFilter);

        // GUI and Screen Handlers
        server.createContext("/api/v1/gameplay/gui", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/gui/open", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/gui/close", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/gui/slot", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/gui/button", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/gui/text", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/gui/mouse", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/gui/act", gameplayHandler).getFilters().add(securityFilter);

        // Extended World Interactions & Targeting
        server.createContext("/api/v1/gameplay/target", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/look-at", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/block/mine", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/block/place", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/block/interact", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/accessory/equip", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/inventory/hotbar", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/chat", gameplayHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/gameplay/key", gameplayHandler).getFilters().add(securityFilter);

        // Dynamic Capabilities Registry Endpoint
        CapabilitiesHandler capHandler = new CapabilitiesHandler();
        server.createContext("/api/v1/capabilities", capHandler).getFilters().add(securityFilter);

        // World Perception & Spatial Intelligence API 3.0
        PerceptionHandler perceptionHandler = new PerceptionHandler(perceptionController);
        server.createContext("/api/v1/world/block/inspect", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/region/scan", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/block/search", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/block/watch", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/container/inspect", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/block-entity/inspect", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/entity/scan", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/entity/inspect", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/entity/track", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/spatial/query", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/raycast/query", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/player/perception", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/navigation/inspect", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/observation/snapshot", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/observation/diff", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/checkpoint", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/rollback", perceptionHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/world/checkpoints", perceptionHandler).getFilters().add(securityFilter);

        // Bridge 4.0 + 5.0 Advanced Diagnostics & Tracing
        DiagnosticsHandler diagHandler = new DiagnosticsHandler();
        server.createContext("/api/v1/diagnostics/events", diagHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/packets", diagHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/packets/config", diagHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/ticks", diagHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/tracer/begin", diagHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/tracer/end", diagHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/mixins", diagHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/diagnostics/errors", diagHandler).getFilters().add(securityFilter);

        // Bridge 4.0 Universal Data Component & Registry Inspection
        InspectionHandler inspectHandler = new InspectionHandler();
        server.createContext("/api/v1/inspect/item", inspectHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/inspect/item/diff", inspectHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/inspect/registry", inspectHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/inspect/tag", inspectHandler).getFilters().add(securityFilter);

        // Bridge 4.0 Deterministic Testing & Temporal Snapshots
        TestingHandler testingHandler = new TestingHandler();
        server.createContext("/api/v1/testing/fixture/setup", testingHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/testing/fixture/cleanup", testingHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/testing/assert", testingHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/testing/snapshot", testingHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/testing/history", testingHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/testing/tick", testingHandler).getFilters().add(securityFilter);

        // Bridge 5.0 Atomic Pipeline Executor
        PipelineHandler pipelineHandler = new PipelineHandler(
            gameplayController,
            perceptionController,
            net.engineeringbridge.adapter.MinecraftAdapterFactory.getAdapter()
        );
        server.createContext("/api/v1/pipeline/run", pipelineHandler).getFilters().add(securityFilter);

        // Bridge 5.1 Live Creative Studio (Iris Shaders, Image Diff, Resource/Data Packs)
        StudioHandler studioHandler = new StudioHandler();
        server.createContext("/api/v1/studio/shader/status", studioHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/studio/shader/reload", studioHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/studio/image/diff", studioHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/studio/packs", studioHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/studio/resourcepack/apply", studioHandler).getFilters().add(securityFilter);
        server.createContext("/api/v1/studio/datapack/reload", studioHandler).getFilters().add(securityFilter);

        server.start();
        LOGGER.info("[Bridge] HTTP Server running on http://127.0.0.1:" + port);
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            LOGGER.info("[Bridge] HTTP Server stopped.");
        }
    }

    public int getPort() {
        return port;
    }

    public String getSessionToken() {
        return sessionToken;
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

    public WorldController getWorldController() {
        return worldController;
    }

    public GameplayController getGameplayController() {
        return gameplayController;
    }

    public WorldPerceptionController getPerceptionController() {
        return perceptionController;
    }

    /**
     * Standalone entrypoint for headless test execution.
     */
    public static void main(String[] args) throws Exception {
        int port = 28888;
        if (args.length > 0) port = Integer.parseInt(args[0]);
        String token = System.getenv("BRIDGE_STANDALONE_TOKEN");
        if ((token == null || token.isBlank()) && args.length > 1) {
            token = args[1];
        }
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Set BRIDGE_STANDALONE_TOKEN before starting the mock server.");
        }

        FrametimeRingBuffer ring = new FrametimeRingBuffer();
        ring.recordFrame(6900000);
        ring.recordFrame(6850000);
        ring.recordFrame(7100000);

        LogRingBuffer logs = new LogRingBuffer();
        logs.log("INFO", "Standalone Bridge started");

        BenchmarkSessionManager bench = new BenchmarkSessionManager();
        GraphicsController gfx = new GraphicsController();
        JfrController jfr = new JfrController(Paths.get("./bridge_jfr_dumps"));
        WorldController world = new WorldController();
        GameplayController gameplay = new GameplayController();
        WorldPerceptionController perception = new WorldPerceptionController();

        BridgeHttpServer bridge = new BridgeHttpServer(port, token, ring, logs, bench, gfx, jfr, world, gameplay, perception);
        bridge.start();

        System.out.println("BRIDGE_STANDALONE_READY " + port);
        Thread.sleep(Long.MAX_VALUE);
    }
}
