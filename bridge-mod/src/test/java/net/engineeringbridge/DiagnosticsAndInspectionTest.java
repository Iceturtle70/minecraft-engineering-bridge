package net.engineeringbridge;

import net.engineeringbridge.adapter.MockMinecraftAdapter;
import net.engineeringbridge.gameplay.GameplayController;
import net.engineeringbridge.server.BridgeHttpServer;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;
import net.engineeringbridge.world.WorldController;
import net.engineeringbridge.world.perception.WorldPerceptionController;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

public class DiagnosticsAndInspectionTest {
    private static BridgeHttpServer server;
    private static MockMinecraftAdapter mockAdapter;
    private static final int TEST_PORT = 28897;
    private static final String TEST_TOKEN = "diag-inspect-test-token-404";
    private static HttpClient client;

    @BeforeAll
    public static void setUp() throws Exception {
        mockAdapter = new MockMinecraftAdapter();
        WorldController worldController = new WorldController(mockAdapter);
        GameplayController gameplayController = new GameplayController(mockAdapter);
        WorldPerceptionController perceptionController = new WorldPerceptionController(mockAdapter);

        server = new BridgeHttpServer(
            TEST_PORT,
            TEST_TOKEN,
            new FrametimeRingBuffer(),
            new LogRingBuffer(),
            null,
            null,
            null,
            worldController,
            gameplayController,
            perceptionController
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

    private HttpResponse<String> post(String path, String jsonBody) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + path))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
            .build();
        return client.send(req, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    public void testDiagnosticsEvents() throws Exception {
        HttpResponse<String> res = get("/api/v1/diagnostics/events");
        assertEquals(200, res.statusCode());
        String body = res.body();
        assertTrue(body.contains("\"events\":"));
        assertTrue(body.contains("\"count\":"));
    }

    @Test
    public void testDiagnosticsPacketsAndConfig() throws Exception {
        // Query packets
        HttpResponse<String> res = get("/api/v1/diagnostics/packets");
        assertEquals(200, res.statusCode());
        assertTrue(res.body().contains("\"packets\":"));

        // Toggle tracing
        HttpResponse<String> postRes = post("/api/v1/diagnostics/packets/config", "{\"enabled\":false}");
        assertEquals(200, postRes.statusCode());
        assertTrue(postRes.body().contains("\"enabled\":false"));
    }

    @Test
    public void testDiagnosticsTicks() throws Exception {
        HttpResponse<String> res = get("/api/v1/diagnostics/ticks?samples=10");
        assertEquals(200, res.statusCode());
        String body = res.body();
        assertTrue(body.contains("\"stats\":"));
        assertTrue(body.contains("\"mean_server_mspt\":"));
    }

    @Test
    public void testTracerBeginAndEnd() throws Exception {
        HttpResponse<String> beginRes = post("/api/v1/diagnostics/tracer/begin", "{\"traceId\":\"test_trace_1\",\"actionName\":\"MINE_TEST\"}");
        assertEquals(200, beginRes.statusCode());
        assertTrue(beginRes.body().contains("\"trace_id\":\"test_trace_1\""));

        HttpResponse<String> endRes = post("/api/v1/diagnostics/tracer/end", "{\"traceId\":\"test_trace_1\"}");
        assertEquals(200, endRes.statusCode());
        assertTrue(endRes.body().contains("\"verification_status\":\"VERIFIED\""));
    }

    @Test
    public void testItemInspectionAndDiff() throws Exception {
        HttpResponse<String> inspectRes = get("/api/v1/inspect/item?targetSlot=MAIN_HAND");
        assertEquals(200, inspectRes.statusCode());
        String body = inspectRes.body();
        assertTrue(body.contains("\"item_id\":\"minecraft:netherite_axe\""));
        assertTrue(body.contains("\"components\":["));
        assertTrue(body.contains("\"minecraft:enchantments\""));

        HttpResponse<String> diffRes = post("/api/v1/inspect/item/diff", "{\"baseSlot\":\"MAIN_HAND\",\"targetSlot\":\"OFF_HAND\"}");
        assertEquals(200, diffRes.statusCode());
        assertTrue(diffRes.body().contains("\"count_delta\":"));
    }

    @Test
    public void testRegistryAndTagQueries() throws Exception {
        HttpResponse<String> regRes = get("/api/v1/inspect/registry?registryId=minecraft:item&limit=10");
        assertEquals(200, regRes.statusCode());
        assertTrue(regRes.body().contains("\"registry_id\":\"minecraft:item\""));
        assertTrue(regRes.body().contains("\"entries\":["));

        HttpResponse<String> tagRes = get("/api/v1/inspect/tag?registryId=minecraft:item&tagId=minecraft:axes");
        assertEquals(200, tagRes.statusCode());
        assertTrue(tagRes.body().contains("\"tag_id\":\"minecraft:axes\""));
        assertTrue(tagRes.body().contains("\"minecraft:diamond_axe\""));
    }

    @Test
    public void testTestFixtureLifecycleAndAssert() throws Exception {
        HttpResponse<String> setupRes = post("/api/v1/testing/fixture/setup", "{\"fixtureId\":\"fix_unit_1\",\"playerHealth\":18.0}");
        assertEquals(200, setupRes.statusCode());
        assertTrue(setupRes.body().contains("\"applied\":true"));

        HttpResponse<String> assertRes = post("/api/v1/testing/assert", "{\"assertionType\":\"STATE\",\"target\":\"player.health\",\"expectedValue\":\"18.0\"}");
        assertEquals(200, assertRes.statusCode());
        assertTrue(assertRes.body().contains("\"passed\":true"));

        HttpResponse<String> cleanupRes = post("/api/v1/testing/fixture/cleanup", "{\"fixtureId\":\"fix_unit_1\"}");
        assertEquals(200, cleanupRes.statusCode());
        assertTrue(cleanupRes.body().contains("\"applied\":true"));
    }

    @Test
    public void testTemporalSnapshotAndHistory() throws Exception {
        HttpResponse<String> snapRes = post("/api/v1/testing/snapshot", "{\"snapshotId\":\"snap_unit_test\"}");
        assertEquals(200, snapRes.statusCode());
        assertTrue(snapRes.body().contains("\"snapshot_id\":\"snap_unit_test\""));
        assertTrue(snapRes.body().contains("\"player\":"));

        HttpResponse<String> histRes = get("/api/v1/testing/history?limit=10");
        assertEquals(200, histRes.statusCode());
        assertTrue(histRes.body().contains("\"snapshots\":["));
        assertTrue(histRes.body().contains("\"timeline_id\":"));
    }

    @Test
    public void testCapabilitiesCount() throws Exception {
        HttpResponse<String> res = get("/api/v1/capabilities");
        assertEquals(200, res.statusCode());
        assertTrue(res.body().contains("\"total\":94"));
        assertTrue(res.body().contains("\"diagnostics.events.query\""));
        assertTrue(res.body().contains("\"inspect.item.components\""));
        assertTrue(res.body().contains("\"testing.fixture.setup\""));
        assertTrue(res.body().contains("\"world.block.interact\""));
        assertTrue(res.body().contains("\"world.command.batch\""));
        assertTrue(res.body().contains("\"gui.mouse.interact\""));
        assertTrue(res.body().contains("\"gui.semantic.act\""));
        assertTrue(res.body().contains("\"pipeline.execute\""));
        assertTrue(res.body().contains("\"world.checkpoint.create\""));
        assertTrue(res.body().contains("\"testing.tick.control\""));
        assertTrue(res.body().contains("\"diagnostics.mixins.inspect\""));
        assertTrue(res.body().contains("\"diagnostics.errors.query\""));
        assertTrue(res.body().contains("\"studio.shader.status\""));
        assertTrue(res.body().contains("\"studio.shader.reload\""));
        assertTrue(res.body().contains("\"studio.image.diff\""));
        assertTrue(res.body().contains("\"studio.packs.list\""));
        assertTrue(res.body().contains("\"studio.resourcepack.apply\""));
        assertTrue(res.body().contains("\"studio.datapack.reload\""));
        assertTrue(res.body().contains("\"studio.mod.hotswap\""));
        assertTrue(res.body().contains("\"studio.project.scaffold\""));
    }
}
