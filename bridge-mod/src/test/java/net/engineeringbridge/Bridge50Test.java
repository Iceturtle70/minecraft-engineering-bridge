package net.engineeringbridge;

import net.engineeringbridge.adapter.MockMinecraftAdapter;
import net.engineeringbridge.benchmark.BenchmarkSessionManager;
import net.engineeringbridge.config.GraphicsController;
import net.engineeringbridge.gameplay.*;
import net.engineeringbridge.profiler.JfrController;
import net.engineeringbridge.server.BridgeHttpServer;
import net.engineeringbridge.server.SimpleJsonParser;
import net.engineeringbridge.telemetry.BridgeRuntimeHooks;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LiveErrorRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;
import net.engineeringbridge.world.WorldController;
import net.engineeringbridge.world.perception.WorldPerceptionController;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class Bridge50Test {
    private static final int TEST_PORT = 28915;
    private static final String TEST_TOKEN = "bridge-5-0-test-token";

    private static BridgeHttpServer server;
    private static HttpClient client;
    private static MockMinecraftAdapter mockAdapter;
    private static LiveErrorRingBuffer errorBuffer;

    @BeforeAll
    public static void setUp() throws Exception {
        mockAdapter = new MockMinecraftAdapter();
        FrametimeRingBuffer frametimes = new FrametimeRingBuffer(128);
        frametimes.recordFrame(8_000_000L);
        LogRingBuffer logs = new LogRingBuffer();
        errorBuffer = new LiveErrorRingBuffer();
        BridgeRuntimeHooks.bind(frametimes, null, errorBuffer);

        Path tempJfr = Files.createTempDirectory("bridge50_jfr");
        server = new BridgeHttpServer(
            TEST_PORT,
            TEST_TOKEN,
            frametimes,
            logs,
            new BenchmarkSessionManager(),
            new GraphicsController(),
            new JfrController(tempJfr),
            new WorldController(mockAdapter),
            new GameplayController(mockAdapter),
            new WorldPerceptionController(mockAdapter)
        );
        server.start();
        client = HttpClient.newHttpClient();
    }

    @AfterAll
    public static void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + path))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String bodyJson) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + path))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(bodyJson))
            .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    public void testLiveErrorRingBufferDeduplicationAndPiggyback() throws Exception {
        errorBuffer.clear();
        errorBuffer.recordError(
            "ERROR", "mod.demo", "java.lang.NullPointerException",
            "boom", List.of("mod.demo.Foo.bar:42")
        );
        errorBuffer.recordError(
            "ERROR", "mod.demo", "java.lang.NullPointerException",
            "boom", List.of("mod.demo.Foo.bar:42")
        );

        HttpResponse<String> errRes = get("/api/v1/diagnostics/errors?since_id=0&limit=10");
        assertEquals(200, errRes.statusCode());
        Map<String, Object> parsed = SimpleJsonParser.parseObject(errRes.body());
        assertEquals(1, SimpleJsonParser.getInt(parsed, "count", -1));
        List<Map<String, Object>> errs = SimpleJsonParser.getObjectList(parsed, "errors");
        assertEquals(2, SimpleJsonParser.getInt(errs.get(0), "count", -1));

        // First mutating call drains unread live_errors piggyback; second does not repeat it
        HttpResponse<String> cmd1 = post("/api/v1/gameplay/command", "{\"command\":\"time set day\",\"allow_mutations\":true}");
        assertEquals(200, cmd1.statusCode());
        assertTrue(cmd1.body().contains("\"live_errors\":["));

        HttpResponse<String> cmd2 = post("/api/v1/gameplay/command", "{\"command\":\"time set noon\",\"allow_mutations\":true}");
        assertEquals(200, cmd2.statusCode());
        assertFalse(cmd2.body().contains("\"live_errors\":["));
    }

    @Test
    public void testCompactNonEmptyAndSinceRevDelta() throws Exception {
        mockAdapter.giveItem("minecraft:stone", 16, null);
        post("/api/v1/gameplay/gui/open", "{\"allow_mutations\":true}");

        HttpResponse<String> full = get("/api/v1/gameplay/gui");
        HttpResponse<String> compact = get("/api/v1/gameplay/gui?non_empty=true&compact=true");
        assertEquals(200, full.statusCode());
        assertEquals(200, compact.statusCode());
        assertTrue(compact.body().length() < full.body().length() / 2, "Expected compact GUI to be much smaller");

        Map<String, Object> cMap = SimpleJsonParser.parseObject(compact.body());
        assertEquals("minecraft:player_inventory", SimpleJsonParser.getString(cMap, "screen_type"));
        long rev = SimpleJsonParser.getLong(cMap, "rev", -1L);
        assertTrue(rev >= 1L);

        HttpResponse<String> unchanged = get("/api/v1/gameplay/gui?non_empty=true&compact=true&since_rev=" + rev);
        assertEquals(200, unchanged.statusCode());
        Map<String, Object> uMap = SimpleJsonParser.parseObject(unchanged.body());
        assertTrue(SimpleJsonParser.getBoolean(uMap, "unchanged", false));

        HttpResponse<String> contCompact = get("/api/v1/world/container/inspect?x=104&y=64&z=-200&non_empty=true&compact=true");
        assertEquals(200, contCompact.statusCode());
        Map<String, Object> contMap = SimpleJsonParser.parseObject(contCompact.body());
        assertEquals(2, SimpleJsonParser.getObjectList(contMap, "slots").size());

        post("/api/v1/gameplay/gui/close", "{\"allow_mutations\":true}");
    }

    @Test
    public void testSemanticGuiActAndSlotDeltas() throws Exception {
        post("/api/v1/gameplay/command", "{\"command\":\"clear @s\",\"allow_mutations\":true}");
        mockAdapter.giveItem("minecraft:diamond", 4, null);
        post("/api/v1/gameplay/gui/open", "{\"allow_mutations\":true}");

        HttpResponse<String> widgetAct = post(
            "/api/v1/gameplay/gui/act",
            "{\"selector\":\"tooltip~=Recipe\",\"button\":0,\"action\":\"CLICK\",\"allow_mutations\":true}"
        );
        assertEquals(200, widgetAct.statusCode(), widgetAct.body());
        Map<String, Object> wMap = SimpleJsonParser.parseObject(widgetAct.body());
        assertTrue(SimpleJsonParser.getBoolean(wMap, "success", false));
        assertEquals("widget", SimpleJsonParser.getString(wMap, "matched_kind"));

        HttpResponse<String> slotAct = post(
            "/api/v1/gameplay/gui/act",
            "{\"selector\":\"slot:item=minecraft:diamond\",\"button\":0,\"action\":\"CLICK\",\"shift\":true,\"allow_mutations\":true}"
        );
        assertEquals(200, slotAct.statusCode(), slotAct.body());
        Map<String, Object> sMap = SimpleJsonParser.parseObject(slotAct.body());
        assertTrue(SimpleJsonParser.getBoolean(sMap, "success", false));
        assertEquals("slot", SimpleJsonParser.getString(sMap, "matched_kind"));
        assertFalse(SimpleJsonParser.getObjectList(sMap, "slot_deltas").isEmpty());

        post("/api/v1/gameplay/gui/close", "{\"allow_mutations\":true}");
    }

    @Test
    public void testCheckpointRollbackTickControlAndMixins() throws Exception {
        HttpResponse<String> cpRes = post(
            "/api/v1/world/checkpoint",
            "{\"checkpoint_id\":\"unit_cp_1\",\"min_x\":100,\"min_y\":63,\"min_z\":-201,\"max_x\":105,\"max_y\":65,\"max_z\":-199,\"include_player\":true,\"allow_mutations\":true}"
        );
        assertEquals(200, cpRes.statusCode(), cpRes.body());
        assertTrue(SimpleJsonParser.getBoolean(SimpleJsonParser.parseObject(cpRes.body()), "success", false));

        // Mutate block inside box
        post("/api/v1/gameplay/block/mine", "{\"x\":104,\"y\":64,\"z\":-200,\"allow_mutations\":true}");
        assertEquals("minecraft:air", mockAdapter.inspectBlock(104, 64, -200).blockId());

        // Rollback restores block & container
        HttpResponse<String> rbRes = post(
            "/api/v1/world/rollback",
            "{\"checkpoint_id\":\"unit_cp_1\",\"allow_mutations\":true}"
        );
        assertEquals(200, rbRes.statusCode(), rbRes.body());
        assertEquals("minecraft:chest", mockAdapter.inspectBlock(104, 64, -200).blockId());

        HttpResponse<String> listCp = get("/api/v1/world/checkpoints");
        assertEquals(200, listCp.statusCode());
        assertTrue(listCp.body().contains("unit_cp_1"));

        // Tick Control
        HttpResponse<String> tFreeze = post("/api/v1/testing/tick", "{\"action\":\"FREEZE\",\"allow_mutations\":true}");
        assertEquals(200, tFreeze.statusCode());
        assertTrue(SimpleJsonParser.getBoolean(SimpleJsonParser.parseObject(tFreeze.body()), "frozen", false));

        HttpResponse<String> tStep = post("/api/v1/testing/tick", "{\"action\":\"STEP\",\"ticks\":10,\"allow_mutations\":true}");
        assertEquals(200, tStep.statusCode());
        assertEquals(10, SimpleJsonParser.getInt(SimpleJsonParser.parseObject(tStep.body()), "ticks_advanced", -1));

        HttpResponse<String> tUnfreeze = post("/api/v1/testing/tick", "{\"action\":\"UNFREEZE\",\"allow_mutations\":true}");
        assertEquals(200, tUnfreeze.statusCode());
        assertFalse(SimpleJsonParser.getBoolean(SimpleJsonParser.parseObject(tUnfreeze.body()), "frozen", true));

        // Mixin inspection
        HttpResponse<String> mxRes = get("/api/v1/diagnostics/mixins?target=HandledScreen");
        assertEquals(200, mxRes.statusCode());
        Map<String, Object> mxMap = SimpleJsonParser.parseObject(mxRes.body());
        assertEquals(1, SimpleJsonParser.getInt(mxMap, "count", -1));
        assertTrue(mxRes.body().contains("HandledScreenAccessor"));
    }

    @Test
    public void testAtomicPipelineWithAutoRollback() throws Exception {
        String pipelineBody = """
            {
              "allow_mutations": true,
              "stop_on_error": true,
              "compact": true,
              "checkpoint_box": {"min_x": 100, "min_y": 63, "min_z": -201, "max_x": 105, "max_y": 65, "max_z": -199},
              "auto_rollback": true,
              "steps": [
                {"op": "command", "command": "time set day"},
                {"op": "give_item", "item_id": "minecraft:emerald", "count": 3},
                {"op": "mine_block", "x": 104, "y": 64, "z": -200},
                {"op": "wait_for", "condition": "block_id", "x": 104, "y": 64, "z": -200, "expected": "minecraft:air"},
                {"op": "gui_open"},
                {"op": "wait_for", "condition": "screen_open", "screen_type": "player_inventory"},
                {"op": "assert", "condition": "inventory_contains", "item_id": "minecraft:emerald", "min_count": 3},
                {"op": "gui_close"}
              ]
            }
            """;

        HttpResponse<String> res = post("/api/v1/pipeline/run", pipelineBody);
        assertEquals(200, res.statusCode(), res.body());
        Map<String, Object> map = SimpleJsonParser.parseObject(res.body());
        assertTrue(SimpleJsonParser.getBoolean(map, "success", false), res.body());
        assertEquals(8, SimpleJsonParser.getInt(map, "succeeded", -1));
        assertEquals(0, SimpleJsonParser.getInt(map, "failed", -1));
        assertTrue(res.body().contains("\"rollback\":{"));
        // Auto-rollback must have restored chest!
        assertEquals("minecraft:chest", mockAdapter.inspectBlock(104, 64, -200).blockId());
    }

    @Test
    public void testSetOfMarkScreenshotProcessorCropAndAnnotate() {
        BufferedImage img = new BufferedImage(854, 480, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.DARK_GRAY);
        g.fillRect(0, 0, 854, 480);
        g.dispose();

        GuiStateSummary gui = new GuiStateSummary(
            true,
            "InventoryScreen",
            "Crafting",
            1,
            List.of(new GuiSlotSummary(36, 8, 142, new ItemStackSummary("minecraft:stone", 16, null, List.of(), false, Map.of()))),
            List.of(new GuiWidgetSummary(0, "ButtonWidget", "Rec", 214, 118, 20, 18, true, true, "Recipe Book", 0)),
            427,
            240,
            139,
            37,
            176,
            166,
            "minecraft:player_inventory"
        );

        ScreenshotImageProcessor.ProcessedImage processed = ScreenshotImageProcessor.process(
            img, gui, "gui", 16, true, false, true
        );
        assertTrue(processed.cropped());
        assertTrue(processed.annotated());
        assertTrue(processed.width() < 854);
        assertTrue(processed.height() < 480);
        assertTrue(processed.legend().containsKey("W0"));
        assertTrue(processed.legend().containsKey("S36"));
        assertTrue(processed.legend().get("S36").contains("minecraft:stone"));
    }
}
