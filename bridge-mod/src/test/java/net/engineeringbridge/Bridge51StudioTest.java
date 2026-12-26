package net.engineeringbridge;

import net.engineeringbridge.adapter.MinecraftAdapterFactory;
import net.engineeringbridge.adapter.MockMinecraftAdapter;
import net.engineeringbridge.benchmark.BenchmarkSessionManager;
import net.engineeringbridge.config.GraphicsController;
import net.engineeringbridge.gameplay.GameplayController;
import net.engineeringbridge.profiler.JfrController;
import net.engineeringbridge.server.BridgeHttpServer;
import net.engineeringbridge.server.SimpleJsonParser;
import net.engineeringbridge.studio.GlslErrorParser;
import net.engineeringbridge.studio.ImageDiffAnalyzer;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;
import net.engineeringbridge.world.WorldController;
import net.engineeringbridge.world.perception.WorldPerceptionController;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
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

public class Bridge51StudioTest {
    private static final int TEST_PORT = 28901;
    private static final String TEST_TOKEN = "studio-51-test-token";
    private static BridgeHttpServer server;
    private static HttpClient http;

    @BeforeAll
    static void startServer() throws Exception {
        MinecraftAdapterFactory.setAdapter(new MockMinecraftAdapter());
        Path jfrTmp = Files.createTempDirectory("studio_51_jfr");
        server = new BridgeHttpServer(
            TEST_PORT,
            TEST_TOKEN,
            new FrametimeRingBuffer(64),
            new LogRingBuffer(64),
            new BenchmarkSessionManager(),
            new GraphicsController(),
            new JfrController(jfrTmp),
            new WorldController(),
            new GameplayController(),
            new WorldPerceptionController()
        );
        server.start();
        http = HttpClient.newHttpClient();
    }

    @AfterAll
    static void stopServer() {
        if (server != null) {
            server.stop();
        }
        MinecraftAdapterFactory.setAdapter(null);
    }

    private static HttpResponse<String> get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + path))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private static HttpResponse<String> post(String path, String jsonBody) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + path))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
            .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void testGlslErrorParserExtractsMultiVendorErrors() {
        List<String> logs = List.of(
            "Error compiling fragment shader /shaders/gbuffers_terrain.fsh",
            "0(142) : error C1008: undefined variable \"bloomStrength\"",
            "ERROR: 0:55: 'v_color' : undeclared identifier",
            "composite.fsh:19: syntax error, unexpected ';'"
        );
        var errors = GlslErrorParser.parse(logs);
        assertTrue(errors.size() >= 3);
        assertEquals(142, errors.get(0).line());
        assertEquals("FRAGMENT", errors.get(0).stage());
        assertTrue(errors.get(0).file().contains("gbuffers_terrain.fsh"));
        assertTrue(errors.stream().anyMatch(e -> e.file().equals("composite.fsh") && e.line() == 19));
    }

    @Test
    void testImageDiffEndpointAndAnalyzer(@TempDir Path tempDir) throws Exception {
        Path before = tempDir.resolve("before.png");
        Path after = tempDir.resolve("after.png");
        Path diffOut = tempDir.resolve("diff.png");

        BufferedImage imgA = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        BufferedImage imgB = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 32; y++) {
            for (int x = 0; x < 32; x++) {
                imgA.setRGB(x, y, new Color(40, 40, 40, 255).getRGB());
                if (x < 16 && y < 16) {
                    imgB.setRGB(x, y, new Color(255, 255, 255, 255).getRGB());
                } else {
                    imgB.setRGB(x, y, new Color(40, 40, 40, 255).getRGB());
                }
            }
        }
        ImageIO.write(imgA, "png", before.toFile());
        ImageIO.write(imgB, "png", after.toFile());

        var direct = ImageDiffAnalyzer.compare(before.toString(), after.toString(), true, diffOut.toString(), 8);
        assertTrue(direct.success());
        assertEquals(25.0, direct.changedPixelsPercent(), 0.1);
        assertTrue(direct.afterMeanLuma() > direct.beforeMeanLuma());
        assertTrue(direct.afterClippedHighPercent() >= 24.5);
        assertTrue(Files.exists(diffOut));

        String payload = SimpleJsonParser.toJson(Map.of(
            "before_path", before.toString(),
            "after_path", after.toString(),
            "write_diff_image", true,
            "pixel_threshold", 8
        ));
        HttpResponse<String> res = post("/api/v1/studio/image/diff", payload);
        assertEquals(200, res.statusCode());
        Map<String, Object> body = SimpleJsonParser.parseObject(res.body());
        assertEquals(Boolean.TRUE, body.get("success"));
        assertEquals(25.0, ((Number) body.get("changed_pixels_percent")).doubleValue(), 0.1);
    }

    @Test
    void testShaderStatusAndReloadEndpoints() throws Exception {
        HttpResponse<String> st = get("/api/v1/studio/shader/status");
        assertEquals(200, st.statusCode());
        Map<String, Object> stObj = SimpleJsonParser.parseObject(st.body());
        assertEquals(Boolean.TRUE, stObj.get("iris_installed"));

        // Mutation guard
        HttpResponse<String> rejected = post("/api/v1/studio/shader/reload", "{\"pack_name\":\"Studio_Dev_Shader\"}");
        assertEquals(403, rejected.statusCode());

        // Valid reload with options
        HttpResponse<String> okRes = post("/api/v1/studio/shader/reload", """
            {
              "pack_name": "Studio_Dev_Shader",
              "enabled": true,
              "options": {"SHADOW_RES": "2048", "BLOOM": "true"},
              "allow_mutations": true
            }
            """);
        assertEquals(200, okRes.statusCode());
        Map<String, Object> okObj = SimpleJsonParser.parseObject(okRes.body());
        assertEquals(Boolean.TRUE, okObj.get("success"));
        assertEquals(Boolean.TRUE, okObj.get("using_iris_pipeline"));
        assertEquals(Boolean.FALSE, okObj.get("fallback_to_vanilla"));

        // Simulated GLSL compile error -> structured errors + fallback_to_vanilla
        HttpResponse<String> failRes = post("/api/v1/studio/shader/reload", """
            {
              "pack_name": "broken_dev_shader",
              "enabled": true,
              "allow_mutations": true
            }
            """);
        assertEquals(200, failRes.statusCode());
        Map<String, Object> failObj = SimpleJsonParser.parseObject(failRes.body());
        assertEquals(Boolean.FALSE, failObj.get("success"));
        assertEquals(Boolean.TRUE, failObj.get("fallback_to_vanilla"));
        assertFalse(SimpleJsonParser.getObjectList(failObj, "parsed_errors").isEmpty());
    }

    @Test
    void testPacksListResourceAndDataPackReloadEndpoints() throws Exception {
        HttpResponse<String> listRes = get("/api/v1/studio/packs");
        assertEquals(200, listRes.statusCode());
        Map<String, Object> listObj = SimpleJsonParser.parseObject(listRes.body());
        assertFalse(SimpleJsonParser.getObjectList(listObj, "resource_packs").isEmpty());
        assertFalse(SimpleJsonParser.getObjectList(listObj, "data_packs").isEmpty());

        HttpResponse<String> rpRes = post("/api/v1/studio/resourcepack/apply", """
            {"enable": ["file/Studio_Test_RP"], "disable": [], "reload": true, "allow_mutations": true}
            """);
        assertEquals(200, rpRes.statusCode());
        Map<String, Object> rpObj = SimpleJsonParser.parseObject(rpRes.body());
        assertEquals(Boolean.TRUE, rpObj.get("success"));
        assertTrue(SimpleJsonParser.getStringList(rpObj, "enabled_packs").contains("file/Studio_Test_RP"));

        HttpResponse<String> dpRes = post("/api/v1/studio/datapack/reload", """
            {"enable": ["file/studio_test_dp"], "disable": [], "allow_mutations": true}
            """);
        assertEquals(200, dpRes.statusCode());
        Map<String, Object> dpObj = SimpleJsonParser.parseObject(dpRes.body());
        assertEquals(Boolean.TRUE, dpObj.get("success"));
        assertTrue(SimpleJsonParser.getStringList(dpObj, "enabled_packs").contains("file/studio_test_dp"));
    }
}
