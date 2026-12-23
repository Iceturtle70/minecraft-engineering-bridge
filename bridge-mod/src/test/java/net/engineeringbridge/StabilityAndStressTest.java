package net.engineeringbridge;

import net.engineeringbridge.config.GraphicsController;
import net.engineeringbridge.profiler.JfrController;
import net.engineeringbridge.server.BridgeHttpServer;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

public class StabilityAndStressTest {
    private static BridgeHttpServer server;
    private static final int TEST_PORT = 28893;
    private static final String TEST_TOKEN = "stress-test-token-xyz-789";
    private static FrametimeRingBuffer ringBuffer;
    private static LogRingBuffer logBuffer;
    private static GraphicsController graphicsController;
    private static JfrController jfrController;
    private static Path tempJfrDir;
    private static HttpClient client;

    @BeforeAll
    public static void setUp() throws Exception {
        ringBuffer = new FrametimeRingBuffer(1000);
        logBuffer = new LogRingBuffer(100);
        graphicsController = new GraphicsController();
        tempJfrDir = Files.createTempDirectory("stress_jfr");
        jfrController = new JfrController(tempJfrDir);

        server = new BridgeHttpServer(TEST_PORT, TEST_TOKEN, ringBuffer, logBuffer, new net.engineeringbridge.benchmark.BenchmarkSessionManager(), graphicsController, jfrController);
        server.start();

        client = HttpClient.newHttpClient();
    }

    @AfterAll
    public static void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    @Test
    public void testHighVolumeFrametimeRingBufferConcurrency() throws InterruptedException {
        FrametimeRingBuffer buffer = new FrametimeRingBuffer(10000);
        int threads = 8;
        int framesPerThread = 12500; // Total 100,000 frames
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch latch = new CountDownLatch(threads);

        for (int t = 0; t < threads; t++) {
            executor.submit(() -> {
                try {
                    for (int i = 0; i < framesPerThread; i++) {
                        buffer.recordFrame(6900000L + (i % 1000));
                    }
                } finally {
                    latch.countDown();
                }
            });
        }

        assertTrue(latch.await(5, TimeUnit.SECONDS));
        executor.shutdown();

        assertEquals(100000, buffer.getTotalFramesRecorded());
        long[] recent = buffer.getRecentFrametimes(10000);
        assertEquals(10000, recent.length);
        for (long val : recent) {
            assertTrue(val >= 6900000L);
        }
    }

    @Test
    public void testLogRingBufferMemoryBound() {
        LogRingBuffer log = new LogRingBuffer(50);
        for (int i = 0; i < 5000; i++) {
            log.log("INFO", "Log message " + i);
        }
        assertEquals(50, log.getRecentLogs().size());
    }

    @Test
    public void testPayloadTooLargeRejection() throws Exception {
        // Build payload larger than 64KB (e.g. 70KB)
        String largeData = "x".repeat(70000);
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/config/graphics"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(largeData))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(413, resp.statusCode());
        assertTrue(resp.body().contains("Payload Too Large"));
    }

    @Test
    public void testMalformedJsonHandling() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/config/graphics"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"render_distance\": broken-json"))
                .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(400, resp.statusCode());
    }

    @Test
    public void testDuplicateCommandIdIdempotency() throws Exception {
        String cmdId = "cmd-unique-idem-001";
        String body = "{\"command_id\":\"" + cmdId + "\",\"render_distance\":14}";

        HttpRequest req1 = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/config/graphics"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> resp1 = client.send(req1, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp1.statusCode());

        // Repeat with identical command_id
        HttpResponse<String> resp2 = client.send(req1, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp2.statusCode());
        assertEquals(resp1.body(), resp2.body());
    }

    @Test
    public void testJfrConflictDetection() throws Exception {
        HttpRequest startReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/profiler/jfr"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"action\":\"START\",\"name\":\"stress-jfr\"}"))
                .build();

        HttpResponse<String> startResp1 = client.send(startReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, startResp1.statusCode());

        // Second start while running must return 409 Conflict
        HttpResponse<String> startResp2 = client.send(startReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(409, startResp2.statusCode());
        assertTrue(startResp2.body().contains("already running"));

        // Clean up: stop JFR
        HttpRequest stopReq = HttpRequest.newBuilder()
                .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/profiler/jfr"))
                .header("X-Bridge-Token", TEST_TOKEN)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"action\":\"STOP\"}"))
                .build();
        client.send(stopReq, HttpResponse.BodyHandlers.ofString());
    }
}
