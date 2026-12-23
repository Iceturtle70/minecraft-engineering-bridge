package net.engineeringbridge;

import net.engineeringbridge.benchmark.BenchmarkSessionManager;
import net.engineeringbridge.config.GraphicsController;
import net.engineeringbridge.profiler.JfrController;
import net.engineeringbridge.server.BridgeHttpServer;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class BridgeServerTest {
    private static BridgeHttpServer server;
    private static final int TEST_PORT = 28889;
    private static final String TEST_TOKEN = "test-token-abcdef-123456";
    private static FrametimeRingBuffer ringBuffer;
    private static LogRingBuffer logBuffer;
    private static BenchmarkSessionManager sessionManager;
    private static GraphicsController graphicsController;
    private static JfrController jfrController;
    private static Path tempJfrDir;
    private static HttpClient client;

    @BeforeAll
    public static void setUp() throws Exception {
        ringBuffer = new FrametimeRingBuffer(100);
        ringBuffer.recordFrame(7500000L);
        ringBuffer.recordFrame(8000000L);

        logBuffer = new LogRingBuffer();
        logBuffer.log("INFO", "Test server initialized");

        sessionManager = new BenchmarkSessionManager();
        graphicsController = new GraphicsController();

        tempJfrDir = Files.createTempDirectory("jfr_test_dumps");
        jfrController = new JfrController(tempJfrDir);

        server = new BridgeHttpServer(TEST_PORT, TEST_TOKEN, ringBuffer, logBuffer, sessionManager, graphicsController, jfrController);
        server.start();

        client = HttpClient.newHttpClient();
    }

    @AfterAll
    public static void tearDown() {
        if (server != null) {
            server.stop();
        }
        if (tempJfrDir != null) {
            try {
                for (File f : tempJfrDir.toFile().listFiles()) f.delete();
                Files.deleteIfExists(tempJfrDir);
            } catch (Exception ignored) {}
        }
    }

    @Test
    public void testHealthEndpointOpenWithoutToken() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/health"))
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"status\":\"UP\""));
        assertTrue(response.body().contains("\"bridge_version\":\"4.1.0\""));
    }

    @Test
    public void testStatusEndpointRequiresToken() throws Exception {
        HttpRequest unauthRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/status"))
                .GET()
                .build();

        HttpResponse<String> unauthResponse = client.send(unauthRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, unauthResponse.statusCode());
        assertTrue(unauthResponse.body().contains("Unauthorized"));

        HttpRequest wrongTokenRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/status"))
                .header("X-Bridge-Token", "wrong-token")
                .GET()
                .build();

        HttpResponse<String> wrongTokenResponse = client.send(wrongTokenRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(401, wrongTokenResponse.statusCode());
    }

    @Test
    public void testStatusEndpointWithValidToken() throws Exception {
        HttpRequest validRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/status"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> validResponse = client.send(validRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, validResponse.statusCode());
        assertTrue(validResponse.body().contains("\"status\":\"VERIFIED\""));
        assertTrue(validResponse.body().contains("\"minecraft\":"));
        assertTrue(validResponse.body().contains("\"jvm\":"));
        assertTrue(validResponse.body().contains("\"graphics\":"));
        assertTrue(validResponse.body().contains("\"window_width\":"));
    }

    @Test
    public void testModsEndpoint() throws Exception {
        HttpRequest validRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/mods"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> validResponse = client.send(validRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, validResponse.statusCode());
        assertTrue(validResponse.body().contains("\"total\":"));
        assertTrue(validResponse.body().contains("\"mods\":"));
        assertTrue(validResponse.body().contains("\"status\":\"VERIFIED\""));
    }

    @Test
    public void testModsEndpointFiltered() throws Exception {
        HttpRequest validRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/mods?q=sodium"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> validResponse = client.send(validRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, validResponse.statusCode());
        assertTrue(validResponse.body().contains("\"id\":\"sodium\""));
        assertFalse(validResponse.body().contains("\"id\":\"voxy\""));
    }

    @Test
    public void testFrametimesEndpoint() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/telemetry/frametimes?limit=10"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, response.statusCode());
        assertTrue(response.body().contains("\"count\":2"));
        assertTrue(response.body().contains("7500000"));
        assertTrue(response.body().contains("8000000"));
    }

    @Test
    public void testBenchmarkSessionLifecycle() throws Exception {
        HttpRequest getReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/benchmark/session"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> getResp = client.send(getReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, getResp.statusCode());
        assertTrue(getResp.body().contains("\"phase\":\"IDLE\""));

        HttpRequest warmupReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/benchmark/session"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"action\":\"START_WARMUP\",\"test_id\":\"test-suite-01\"}"))
                .build();

        HttpResponse<String> warmupResp = client.send(warmupReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, warmupResp.statusCode());
        assertTrue(warmupResp.body().contains("\"phase\":\"WARMUP\""));

        HttpRequest stopReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/benchmark/session"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"action\":\"STOP\",\"test_id\":\"test-suite-01\"}"))
                .build();

        HttpResponse<String> stopResp = client.send(stopReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, stopResp.statusCode());
        assertTrue(stopResp.body().contains("\"phase\":\"IDLE\""));
    }

    @Test
    public void testGraphicsUpdateAndRollback() throws Exception {
        HttpRequest updateReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/config/graphics"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"render_distance\": 18, \"max_fps\": 144, \"vsync\": true}"))
                .build();

        HttpResponse<String> updateResp = client.send(updateReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, updateResp.statusCode());
        assertTrue(updateResp.body().contains("\"success\":true"));

        HttpRequest rollbackReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/config/rollback"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();

        HttpResponse<String> rollbackResp = client.send(rollbackReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, rollbackResp.statusCode());
        assertTrue(rollbackResp.body().contains("\"success\":true"));
        assertTrue(rollbackResp.body().contains("\"restored\":true"));
    }

    @Test
    public void testJfrLifecycle() throws Exception {
        // 1. Start JFR
        HttpRequest startReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/profiler/jfr"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"action\":\"START\",\"name\":\"unit-test-jfr\",\"preset\":\"default\"}"))
                .build();

        HttpResponse<String> startResp = client.send(startReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, startResp.statusCode());
        assertTrue(startResp.body().contains("\"status\":\"RUNNING\""));

        // 2. Query JFR Status
        HttpRequest statusReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/profiler/jfr"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> statusResp = client.send(statusReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, statusResp.statusCode());
        assertTrue(statusResp.body().contains("\"is_recording\":true"));

        // 3. Stop JFR
        HttpRequest stopReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/profiler/jfr"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"action\":\"STOP\"}"))
                .build();

        HttpResponse<String> stopResp = client.send(stopReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, stopResp.statusCode());
        assertTrue(stopResp.body().contains("\"status\":\"STOPPED\""));
        assertTrue(stopResp.body().contains("\"dump_path\":"));
        assertTrue(stopResp.body().contains("\"file_size_bytes\":"));
    }

    @Test
    public void testDiagnosticsEndpoints() throws Exception {
        // 1. Thread Dump
        HttpRequest threadReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/diagnostics/threads"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> threadResp = client.send(threadReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, threadResp.statusCode());
        assertTrue(threadResp.body().contains("\"total_threads\":"));
        assertTrue(threadResp.body().contains("\"deadlocked_count\":0"));

        // 2. GC Info
        HttpRequest gcReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/diagnostics/gc"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> gcResp = client.send(gcReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, gcResp.statusCode());
        assertTrue(gcResp.body().contains("\"gc_collectors\":"));
        assertTrue(gcResp.body().contains("\"memory_pools\":"));
    }

    @Test
    public void testWorldManagementEndpoints() throws Exception {
        // 1. List available worlds
        HttpRequest listReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/worlds"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> listResp = client.send(listReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, listResp.statusCode());
        assertTrue(listResp.body().contains("\"total\":2"));
        assertTrue(listResp.body().contains("Benchmark_Test_World"));

        // 2. Join singleplayer world
        HttpRequest joinReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/world/join"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"world_name\":\"Benchmark_Test_World\"}"))
                .build();

        HttpResponse<String> joinResp = client.send(joinReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, joinResp.statusCode());
        assertTrue(joinResp.body().contains("\"success\":true"));
        assertTrue(joinResp.body().contains("\"in_world\":true"));

        // 3. Status reflects in_game and world_name
        HttpRequest statusReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/status"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .GET()
                .build();

        HttpResponse<String> statusResp = client.send(statusReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, statusResp.statusCode());
        assertTrue(statusResp.body().contains("\"in_game\":true"));
        assertTrue(statusResp.body().contains("\"world_name\":\"Benchmark_Test_World\""));

        // 4. Leave world
        HttpRequest leaveReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/world/leave"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{}"))
                .build();

        HttpResponse<String> leaveResp = client.send(leaveReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, leaveResp.statusCode());
        assertTrue(leaveResp.body().contains("\"success\":true"));
        assertTrue(leaveResp.body().contains("\"in_world\":false"));

        // 5. Status reflects left world
        HttpResponse<String> statusAfterResp = client.send(statusReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, statusAfterResp.statusCode());
        assertTrue(statusAfterResp.body().contains("\"in_game\":false"));
    }
}
