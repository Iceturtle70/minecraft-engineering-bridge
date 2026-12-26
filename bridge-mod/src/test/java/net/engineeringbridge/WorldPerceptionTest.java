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

public class WorldPerceptionTest {
    private static BridgeHttpServer server;
    private static MockMinecraftAdapter mockAdapter;
    private static final int TEST_PORT = 28896;
    private static final String TEST_TOKEN = "perception-test-token-777";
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
    public void testCapabilitiesContainWorldPerception() throws Exception {
        HttpResponse<String> resp = get("/api/v1/capabilities");
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("world.block.inspect"));
        assertTrue(resp.body().contains("world.region.scan"));
        assertTrue(resp.body().contains("world.container.inspect"));
        assertTrue(resp.body().contains("world.entity.scan"));
        assertTrue(resp.body().contains("player.perception.read"));
        assertTrue(resp.body().contains("world.navigation.inspect"));
    }

    @Test
    public void testBlockInspectStairs() throws Exception {
        HttpResponse<String> resp = get("/api/v1/world/block/inspect?x=102&y=64&z=-200");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"block_id\":\"minecraft:oak_stairs\""));
        assertTrue(body.contains("\"facing\":\"north\""));
        assertTrue(body.contains("\"half\":\"bottom\""));
        assertTrue(body.contains("\"shape\":\"straight\""));
        assertTrue(body.contains("\"solid\":true"));
        assertTrue(body.contains("\"status\":\"VERIFIED\""));
    }

    @Test
    public void testDoorOpenAndClosed() throws Exception {
        // Closed door at (103, 64, -200)
        HttpResponse<String> respClosed = get("/api/v1/world/block/inspect?x=103&y=64&z=-200");
        assertEquals(200, respClosed.statusCode());
        assertTrue(respClosed.body().contains("\"block_id\":\"minecraft:oak_door\""));
        assertTrue(respClosed.body().contains("\"open\":\"false\""));

        // Open door at (103, 64, -199)
        HttpResponse<String> respOpen = get("/api/v1/world/block/inspect?x=103&y=64&z=-199");
        assertEquals(200, respOpen.statusCode());
        assertTrue(respOpen.body().contains("\"block_id\":\"minecraft:oak_door\""));
        assertTrue(respOpen.body().contains("\"open\":\"true\""));
    }

    @Test
    public void testContainerInspectChest() throws Exception {
        HttpResponse<String> resp = get("/api/v1/world/container/inspect?x=104&y=64&z=-200");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"block_entity_type\":\"minecraft:chest\""));
        assertTrue(body.contains("\"size\":27"));
        assertTrue(body.contains("\"item_id\":\"minecraft:diamond\""));
        assertTrue(body.contains("\"count\":3"));
        assertTrue(body.contains("\"item_id\":\"minecraft:golden_apple\""));
        assertTrue(body.contains("\"count\":2"));
    }

    @Test
    public void testContainerInspectFurnace() throws Exception {
        HttpResponse<String> resp = get("/api/v1/world/container/inspect?x=105&y=64&z=-200");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"block_entity_type\":\"minecraft:furnace\""));
        assertTrue(body.contains("\"cook_time\":50"));
        assertTrue(body.contains("\"cook_time_total\":200"));
        assertTrue(body.contains("\"burn_time\":120"));
        assertTrue(body.contains("\"fuel_time\":1600"));
        assertTrue(body.contains("\"item_id\":\"minecraft:raw_iron\""));
    }

    @Test
    public void testModBlockDynamicPerception() throws Exception {
        HttpResponse<String> resp = get("/api/v1/world/block/inspect?x=106&y=64&z=-200");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"block_id\":\"techmod:quantum_generator\""));
        assertTrue(body.contains("\"namespace\":\"techmod\""));
        assertTrue(body.contains("\"active\":\"true\""));
        assertTrue(body.contains("\"tier\":\"3\""));
    }

    @Test
    public void testEntityScanAndInspect() throws Exception {
        HttpResponse<String> resp = post("/api/v1/world/entity/scan", "{\"radius\":30.0}");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"entity_type\":\"minecraft:zombie\""));
        assertTrue(body.contains("\"category\":\"MONSTER\""));
        assertTrue(body.contains("\"health\":20.0"));

        // Single inspection
        HttpResponse<String> inspectResp = get("/api/v1/world/entity/inspect?uuid=11111111-2222-3333-4444-555555555555");
        assertEquals(200, inspectResp.statusCode());
        assertTrue(inspectResp.body().contains("\"custom_name\":\"Test Zombie\""));

        // Entity tracking
        HttpResponse<String> trackResp = post("/api/v1/world/entity/track", "{\"uuid\":\"11111111-2222-3333-4444-555555555555\"}");
        assertEquals(200, trackResp.statusCode());
        assertTrue(trackResp.body().contains("\"tracked\":true"));
        assertTrue(trackResp.body().contains("\"is_alive\":true"));
    }

    @Test
    public void testDroppedItemPerception() throws Exception {
        HttpResponse<String> resp = post("/api/v1/world/entity/scan", "{\"category\":\"ITEM\",\"radius\":30.0}");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"entity_type\":\"minecraft:item\""));
        assertTrue(body.contains("\"dropped_item\":{\"item_id\":\"minecraft:golden_apple\",\"count\":5}"));
    }

    @Test
    public void testPlayerPerception() throws Exception {
        HttpResponse<String> resp = get("/api/v1/player/perception");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"position\":{\"x\":100.0,\"y\":64.0,\"z\":-200.0}"));
        assertTrue(body.contains("\"look_vector\":{"));
        assertTrue(body.contains("\"crosshair_target\":{"));
        assertTrue(body.contains("\"interaction_reach\":4.5"));
        assertTrue(body.contains("\"attack_reach\":3.0"));
    }

    @Test
    public void testRegionScanAndPagination() throws Exception {
        String reqBody = "{\"min_x\":100,\"min_y\":63,\"min_z\":-205,\"max_x\":106,\"max_y\":65,\"max_z\":-195,\"limit\":10,\"offset\":0}";
        HttpResponse<String> resp = post("/api/v1/world/region/scan", reqBody);
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"returned_count\":10"));
        assertTrue(body.contains("\"has_more\":true"));
        assertTrue(body.contains("\"next_offset\":10"));
    }

    @Test
    public void testBlockSearch() throws Exception {
        String reqBody = "{\"origin_x\":100,\"origin_y\":64,\"origin_z\":-200,\"radius\":10,\"block_id\":\"minecraft:oak_stairs\"}";
        HttpResponse<String> resp = post("/api/v1/world/block/search", reqBody);
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"total_found\":1"));
        assertTrue(resp.body().contains("\"block_id\":\"minecraft:oak_stairs\""));
    }

    @Test
    public void testBlockWatchAndChangeDetection() throws Exception {
        // 1. Register watch on (102, 64, -200)
        String regBody = "{\"x\":102,\"y\":64,\"z\":-200,\"action\":\"REGISTER\"}";
        HttpResponse<String> regResp = post("/api/v1/world/block/watch", regBody);
        assertEquals(200, regResp.statusCode());
        assertTrue(regResp.body().contains("\"has_changed\":false"));
        assertTrue(regResp.body().contains("\"current_block_id\":\"minecraft:oak_stairs\""));

        // 2. Mine block at (102, 64, -200)
        mockAdapter.mineBlock(102, 64, -200, 500);

        // 3. Check watch
        String checkBody = "{\"x\":102,\"y\":64,\"z\":-200,\"action\":\"CHECK\"}";
        HttpResponse<String> checkResp = post("/api/v1/world/block/watch", checkBody);
        assertEquals(200, checkResp.statusCode());
        assertTrue(checkResp.body().contains("\"has_changed\":true"));
        assertTrue(checkResp.body().contains("\"previous_block_id\":\"minecraft:oak_stairs\""));
        assertTrue(checkResp.body().contains("\"current_block_id\":\"minecraft:air\""));
    }

    @Test
    public void testSpatialQueryAndClearance() throws Exception {
        String reqBody = "{\"origin_x\":100,\"origin_y\":64,\"origin_z\":-200,\"radius\":4,\"check_walkable\":true}";
        HttpResponse<String> resp = post("/api/v1/world/spatial/query", reqBody);
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"solid_count\":"));
        assertTrue(resp.body().contains("\"nodes\":["));
        assertTrue(resp.body().contains("\"walkable\":true"));
    }

    @Test
    public void testNavigationInspect() throws Exception {
        String reqBody = "{\"start_x\":100.0,\"start_y\":64.0,\"start_z\":-200.0,\"dest_x\":105.0,\"dest_y\":64.0,\"dest_z\":-200.0}";
        HttpResponse<String> resp = post("/api/v1/world/navigation/inspect", reqBody);
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"path_found\":true"));
        assertTrue(body.contains("\"waypoints\":["));
        assertTrue(body.contains("\"node_count\":"));
    }

    @Test
    public void testObservationSnapshotAndDiff() throws Exception {
        // 1. Take snapshot
        String snapBody = "{\"min_x\":100,\"min_y\":63,\"min_z\":-202,\"max_x\":106,\"max_y\":66,\"max_z\":-198,\"custom_id\":\"test_snap_1\"}";
        HttpResponse<String> snapResp = post("/api/v1/world/observation/snapshot", snapBody);
        assertEquals(200, snapResp.statusCode());
        assertTrue(snapResp.body().contains("\"snapshot_id\":\"test_snap_1\""));

        // 2. Place a cobblestone block
        mockAdapter.placeBlock(101, 64, -200, "UP");

        // 3. Diff snapshot against current world
        String diffBody = "{\"base_snapshot_id\":\"test_snap_1\"}";
        HttpResponse<String> diffResp = post("/api/v1/world/observation/diff", diffBody);
        assertEquals(200, diffResp.statusCode());
        String body = diffResp.body();
        assertTrue(body.contains("\"base_snapshot_id\":\"test_snap_1\""));
        assertTrue(body.contains("\"added_blocks_count\":1") || body.contains("\"modified_blocks_count\":1"));
    }

    @Test
    public void testUnloadedRegionHandling() throws Exception {
        HttpResponse<String> resp = get("/api/v1/world/block/inspect?x=50000&y=64&z=50000");
        assertEquals(200, resp.statusCode());
        String body = resp.body();
        assertTrue(body.contains("\"status\":\"NOT_LOADED\""));
        assertTrue(body.contains("\"loaded\":false"));
    }

    @Test
    public void testTransferApiContainerAndBlockEntityNbt() throws Exception {
        // 1. Transfer API storage with explicit side
        HttpResponse<String> transferResp = get("/api/v1/world/container/inspect?x=109&y=64&z=-200&side=north");
        assertEquals(200, transferResp.statusCode());
        String transferBody = transferResp.body();
        assertTrue(transferBody.contains("\"block_entity_type\":\"toms_storage:inventory_connector\""));
        assertTrue(transferBody.contains("\"storage_source\":\"FABRIC_TRANSFER_API\""));
        assertTrue(transferBody.contains("\"storage_side\":\"north\""));
        assertTrue(transferBody.contains("\"size\":288"));
        assertTrue(transferBody.contains("\"item_id\":\"minecraft:iron_ingot\""));
        assertTrue(transferBody.contains("\"nbt\":null"));

        // 2. Non-container BlockEntity (Beacon) via block-entity/inspect
        HttpResponse<String> beaconResp = get("/api/v1/world/block-entity/inspect?x=107&y=64&z=-200");
        assertEquals(200, beaconResp.statusCode());
        String beaconBody = beaconResp.body();
        assertTrue(beaconBody.contains("\"status\":\"VERIFIED\""));
        assertTrue(beaconBody.contains("\"block_entity_type\":\"minecraft:beacon\""));
        assertTrue(beaconBody.contains("\"storage_source\":\"BLOCK_ENTITY_ONLY\""));
        assertTrue(beaconBody.contains("\"nbt_snbt\":"));
        assertTrue(beaconBody.contains("\"nbt\":{\"id\":\"minecraft:beacon\",\"Levels\":4"));

        // 3. container/inspect with include_nbt=true
        HttpResponse<String> chestNbtResp = get("/api/v1/world/container/inspect?x=104&y=64&z=-200&include_nbt=true");
        assertEquals(200, chestNbtResp.statusCode());
        assertTrue(chestNbtResp.body().contains("\"nbt\":{\"id\":\"minecraft:chest\""));
    }
}
