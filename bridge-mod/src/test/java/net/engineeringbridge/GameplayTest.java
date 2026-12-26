package net.engineeringbridge;

import net.engineeringbridge.adapter.MockMinecraftAdapter;
import net.engineeringbridge.gameplay.GameplayController;
import net.engineeringbridge.server.BridgeHttpServer;
import net.engineeringbridge.telemetry.FrametimeRingBuffer;
import net.engineeringbridge.telemetry.LogRingBuffer;
import net.engineeringbridge.world.WorldController;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.*;

public class GameplayTest {
    private static BridgeHttpServer server;
    private static MockMinecraftAdapter mockAdapter;
    private static final int TEST_PORT = 28892;
    private static final String TEST_TOKEN = "gameplay-test-token-12345";
    private static HttpClient client;

    @BeforeAll
    public static void setUp() throws Exception {
        mockAdapter = new MockMinecraftAdapter();
        WorldController worldController = new WorldController(mockAdapter);
        GameplayController gameplayController = new GameplayController(mockAdapter);

        server = new BridgeHttpServer(
            TEST_PORT,
            TEST_TOKEN,
            new FrametimeRingBuffer(),
            new LogRingBuffer(),
            null,
            null,
            null,
            worldController,
            gameplayController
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

    @Test
    public void testPlayerStateRetrieval() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/state"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"in_game\":true"));
        assertTrue(resp.body().contains("\"health\":20.0"));
        assertTrue(resp.body().contains("\"food_level\":20"));
        assertTrue(resp.body().contains("\"world\":{"));
    }

    @Test
    public void testPlayerLookUpdate() throws Exception {
        String body = "{\"yaw\":180.0,\"pitch\":-15.5,\"allow_mutations\":true}";
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/look"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"status\":\"OK\""));

        // Verify state
        assertEquals(180.0f, mockAdapter.getPlayerState().rotation().yaw(), 0.01f);
        assertEquals(-15.5f, mockAdapter.getPlayerState().rotation().pitch(), 0.01f);
    }

    @Test
    public void testPlayerMovementInput() throws Exception {
        double startX = mockAdapter.getPlayerState().position().x();
        String body = "{\"forward\":1.0,\"sideways\":0.0,\"jump\":true,\"sprint\":true,\"duration_ms\":500,\"allow_mutations\":true}";
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/input"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"status\":\"OK\""));

        double endX = mockAdapter.getPlayerState().position().x();
        assertTrue(endX > startX, "X coordinate should have increased after forward movement");
    }

    @Test
    public void testItemGiveEquipAndEatCycle() throws Exception {
        // 1. Give Golden Apple
        String giveBody = "{\"item_id\":\"minecraft:golden_apple\",\"count\":2,\"custom_name\":\"Test Apple\",\"allow_mutations\":true}";
        HttpRequest giveReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/inventory/give"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(giveBody))
            .build();

        HttpResponse<String> giveResp = client.send(giveReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, giveResp.statusCode());

        // Verify main hand has the item
        assertEquals("minecraft:golden_apple", mockAdapter.getPlayerState().inventory().mainHand().itemId());
        assertEquals(2, mockAdapter.getPlayerState().inventory().mainHand().count());

        // 2. Perform EAT action
        String eatBody = "{\"action\":\"EAT\",\"hand\":\"MAIN_HAND\",\"duration_ms\":1600,\"allow_mutations\":true}";
        HttpRequest eatReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/action"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(eatBody))
            .build();

        HttpResponse<String> eatResp = client.send(eatReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, eatResp.statusCode());
        assertTrue(eatResp.body().contains("\"status\":\"OK\""));

        // Verify 1 apple consumed
        assertEquals(1, mockAdapter.getPlayerState().inventory().mainHand().count());

        // Verify effects applied
        boolean hasRegen = mockAdapter.getPlayerState().activeEffects().stream().anyMatch(e -> e.id().equals("minecraft:regeneration"));
        boolean hasAbsorption = mockAdapter.getPlayerState().activeEffects().stream().anyMatch(e -> e.id().equals("minecraft:absorption"));
        assertTrue(hasRegen, "Regeneration effect should be active after eating golden apple");
        assertTrue(hasAbsorption, "Absorption effect should be active after eating golden apple");
    }

    @Test
    public void testScreenshotCapture() throws Exception {
        String shotBody = "{\"filename_prefix\":\"unit_test_capture\"}";
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/screenshot"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(shotBody))
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"status\":\"OK\""));
        assertTrue(resp.body().contains("\"filename\":\"unit_test_capture_"));
        assertTrue(resp.body().contains("\"width\":1920"));
    }

    @Test
    public void testEmergencyStop() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/stop"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .POST(HttpRequest.BodyPublishers.noBody())
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"emergency_stop\":true"));
    }

    @Test
    public void testMutationDeniedWithoutAllowMutationsFlag() throws Exception {
        String body = "{\"yaw\":90.0,\"pitch\":0.0}"; // allow_mutations missing
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/look"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(403, resp.statusCode());
        assertTrue(resp.body().contains("allow_mutations"));
    }

    @Test
    public void testMutationDeniedInProtectedWorld() throws Exception {
        // Switch to protected world
        mockAdapter.joinSingleplayer("Production_Survival_World");

        String body = "{\"yaw\":90.0,\"pitch\":0.0,\"allow_mutations\":true}";
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/look"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(403, resp.statusCode());
        assertTrue(resp.body().contains("protected against automated gameplay mutations"));

        // Reset to test world
        mockAdapter.joinSingleplayer("Benchmark_Test_World");
    }

    @Test
    public void testCapabilitiesEndpoint() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/capabilities"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();

        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"status\":\"OK\""));
        assertTrue(resp.body().contains("\"player.state.read\""));
        assertTrue(resp.body().contains("\"gui.slot.click\""));
        assertTrue(resp.body().contains("\"mod.accessories.read\""));
    }

    @Test
    public void testGuiOpenInspectAndCloseCycle() throws Exception {
        // 1. Open GUI
        HttpRequest openReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/open"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> openResp = client.send(openReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, openResp.statusCode());

        // 2. Inspect GUI State
        HttpRequest guiReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();
        HttpResponse<String> guiResp = client.send(guiReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, guiResp.statusCode());
        assertTrue(guiResp.body().contains("\"has_active_screen\":true"));
        assertTrue(guiResp.body().contains("\"screen_class\":\"InventoryScreen\""));

        // 3. Click GUI Slot
        HttpRequest slotReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/slot"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"slot_id\":0,\"button\":0,\"action_type\":\"PICKUP\",\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> slotResp = client.send(slotReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, slotResp.statusCode());

        // 4. Close GUI
        HttpRequest closeReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/close"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> closeResp = client.send(closeReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, closeResp.statusCode());

        // Verify closed
        HttpResponse<String> guiResp2 = client.send(guiReq, HttpResponse.BodyHandlers.ofString());
        assertTrue(guiResp2.body().contains("\"has_active_screen\":false"));
    }

    @Test
    public void testTargetQueryAndLookAt() throws Exception {
        // Query target
        HttpRequest targetReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/target"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();
        HttpResponse<String> targetResp = client.send(targetReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, targetResp.statusCode());
        assertTrue(targetResp.body().contains("\"target_type\":\"BLOCK\""));
        assertTrue(targetResp.body().contains("\"block_id\":\"minecraft:cherry_log\""));

        // Look at coordinates
        HttpRequest lookReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/look-at"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"x\":150.0,\"y\":70.0,\"z\":-250.0,\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> lookResp = client.send(lookReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, lookResp.statusCode());
        assertTrue(lookResp.body().contains("\"status\":\"OK\""));
    }

    @Test
    public void testBlockMiningAndPlacement() throws Exception {
        HttpRequest mineReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/block/mine"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"x\":100,\"y\":64,\"z\":-195,\"duration_ms\":500,\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> mineResp = client.send(mineReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, mineResp.statusCode());
        assertTrue(mineResp.body().contains("\"action\":\"MINE\""));

        HttpRequest placeReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/block/place"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"x\":100,\"y\":65,\"z\":-195,\"face\":\"up\",\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> placeResp = client.send(placeReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, placeResp.statusCode());
        assertTrue(placeResp.body().contains("\"action\":\"PLACE\""));
    }

    @Test
    public void testAccessoryEquipping() throws Exception {
        // Give an accessory item
        mockAdapter.giveItem("examplebridge:crown", 1, "Demo Cherry Crown");

        HttpRequest equipReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/accessory/equip"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"source_slot\":0,\"accessory_slot\":\"hat\",\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> equipResp = client.send(equipReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, equipResp.statusCode());
        assertTrue(equipResp.body().contains("\"action\":\"EQUIP_ACCESSORY\""));

        // Verify accessory slot populated
        boolean equipped = mockAdapter.getPlayerState().inventory().accessories().stream()
            .anyMatch(a -> a.slotName().equals("hat") && a.item().itemId().contains("crown"));
        assertTrue(equipped, "Accessory crown should be in slot 'hat'");
    }

    @Test
    public void testHotbarSlotSelection() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/inventory/hotbar"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"slot_index\":4,\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"action\":\"HOTBAR\""));
        assertEquals(4, mockAdapter.getPlayerState().inventory().selectedSlot());
    }

    @Test
    public void testChatRetrieval() throws Exception {
        mockAdapter.addMockChatMessage("CHAT", "TestPlayer", "Testing autonomous chat HUD");

        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/chat?limit=10&query=autonomous"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"adapter_type\":\"MOCK\""));
        assertTrue(resp.body().contains("Testing autonomous chat HUD"));
        assertTrue(resp.body().contains("\"sender\":\"TestPlayer\""));
    }

    @Test
    public void testKeyPressAndScreenToggle() throws Exception {
        // Press 'K' to open ExampleBridgeScreen
        HttpRequest keyReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/key"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"key_code\":75,\"key_name\":\"K\",\"duration_ms\":100,\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> keyResp = client.send(keyReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, keyResp.statusCode());
        assertTrue(keyResp.body().contains("\"action\":\"KEY_PRESS\""));
        assertTrue(mockAdapter.getGuiState().hasActiveScreen());
        assertEquals("org.example.examplebridge.gui.ExampleBridgeScreen", mockAdapter.getGuiState().screenClass());

        // Press 'ESC' to close screen
        HttpRequest escReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/key"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"key_name\":\"ESC\",\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> escResp = client.send(escReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, escResp.statusCode());
        assertFalse(mockAdapter.getGuiState().hasActiveScreen());
    }

    @Test
    public void testDamageAndHealthEndpoints() throws Exception {
        // Set health to 18
        HttpRequest healthReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/health"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"health\":18.0,\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> healthResp = client.send(healthReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, healthResp.statusCode());
        assertTrue(healthResp.body().contains("\"action\":\"SET_HEALTH\""));
        assertEquals(18.0f, mockAdapter.getPlayerState().health());

        // Inflict 14 damage (health drops to 4, triggers emergency rescue if medallion equipped)
        HttpRequest dmgReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/damage"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"amount\":14.0,\"damage_type\":\"generic\",\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> dmgResp = client.send(dmgReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, dmgResp.statusCode());
        assertTrue(dmgResp.body().contains("\"action\":\"DAMAGE\""));
        assertEquals(4.0f, mockAdapter.getPlayerState().health());
    }

    @Test
    public void testGiveItemWithLoreAndCustomData() throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/give"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(
                "{\"item_id\":\"minecraft:heart_of_the_sea\",\"count\":1,\"custom_name\":\"§dDemo Heart Medallion\"," +
                "\"lore\":[\"§7Demo accessory item\"],\"custom_data\":{\"examplebridge:item_id\":\"medallion\"},\"allow_mutations\":true}"
            ))
            .build();
        HttpResponse<String> resp = client.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode());
        assertTrue(resp.body().contains("\"success\":true"));
        assertEquals("minecraft:heart_of_the_sea", mockAdapter.getPlayerState().inventory().mainHand().itemId());
        assertEquals("§dDemo Heart Medallion", mockAdapter.getPlayerState().inventory().mainHand().customName());
    }

    @Test
    public void testBlockInteractAndUseWithSneak() throws Exception {
        // 1. Direct block/interact with sneak=true
        String interactBody = "{\"x\":104,\"y\":64,\"z\":-200,\"face\":\"north\",\"hand\":\"OFF_HAND\",\"sneak\":true,\"inside_block\":false,\"allow_mutations\":true}";
        HttpRequest interactReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/block/interact"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(interactBody))
            .build();
        HttpResponse<String> interactResp = client.send(interactReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, interactResp.statusCode());
        assertTrue(interactResp.body().contains("\"action\":\"INTERACT_BLOCK\""));
        assertTrue(interactResp.body().contains("\"action_result\":\"SUCCESS\""));

        // 2. Quarantine rejection without allow_mutations
        String blockedBody = "{\"x\":104,\"y\":64,\"z\":-200,\"face\":\"up\"}";
        HttpRequest blockedReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/block/interact"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(blockedBody))
            .build();
        HttpResponse<String> blockedResp = client.send(blockedReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(403, blockedResp.statusCode());

        // 3. USE action with sneak=true
        String useBody = "{\"action\":\"USE\",\"hand\":\"MAIN_HAND\",\"sneak\":true,\"allow_mutations\":true}";
        HttpRequest useReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/action"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(useBody))
            .build();
        HttpResponse<String> useResp = client.send(useReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, useResp.statusCode());
        assertTrue(useResp.body().contains("\"action_result\":"));
    }

    @Test
    public void testCommandFeedbackAndBatchExecution() throws Exception {
        // 1. Single command returns direct feedback, command_success, command_result
        HttpRequest singleReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/command"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"command\":\"/time set day\",\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> singleResp = client.send(singleReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, singleResp.statusCode());
        assertTrue(singleResp.body().contains("\"command_success\":true"));
        assertTrue(singleResp.body().contains("\"command_result\":1"));
        assertTrue(singleResp.body().contains("\"feedback\":["));

        // 2. Batch command with brackets & escaped quotes
        String batchBody = "{\"commands\":[\"setblock 10 64 10 minecraft:barrel[facing=up]\",\"tellraw @p \\\"hello [world]\\\"\",\"fail_cmd\"],\"stop_on_error\":false,\"include_feedback\":true,\"allow_mutations\":true}";
        HttpRequest batchReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/commands/batch"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(batchBody))
            .build();
        HttpResponse<String> batchResp = client.send(batchReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, batchResp.statusCode());
        assertTrue(batchResp.body().contains("\"total\":3"));
        assertTrue(batchResp.body().contains("\"succeeded\":2"));
        assertTrue(batchResp.body().contains("\"failed\":1"));
        assertTrue(batchResp.body().contains("minecraft:barrel[facing=up]"));

        // 3. Batch payload > 64KB (e.g. 90KB) is accepted up to 1MB
        StringBuilder largeBatch = new StringBuilder("{\"allow_mutations\":true,\"include_feedback\":false,\"commands\":[");
        int count = 1600;
        for (int i = 0; i < count; i++) {
            if (i > 0) largeBatch.append(",");
            largeBatch.append("\"setblock ").append(i).append(" 64 0 minecraft:stone[snowy=false]\"");
        }
        largeBatch.append("]}");
        assertTrue(largeBatch.length() > 65536);
        HttpRequest largeReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/commands/batch"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(largeBatch.toString()))
            .build();
        HttpResponse<String> largeResp = client.send(largeReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, largeResp.statusCode());
        assertTrue(largeResp.body().contains("\"total\":1600"));
        assertTrue(largeResp.body().contains("\"succeeded\":1600"));
    }

    @Test
    public void testGuiMouseAndExtendedGuiState() throws Exception {
        // 1. Fail cleanly when no screen is open
        HttpRequest closedReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/mouse"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"x\":90,\"y\":125,\"button\":0,\"action\":\"CLICK\",\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> closedResp = client.send(closedReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(400, closedResp.statusCode());
        assertTrue(closedResp.body().contains("No active GUI screen open"));

        // 2. Open Inventory GUI and inspect extended metadata
        HttpRequest openReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/open"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"allow_mutations\":true}"))
            .build();
        assertEquals(200, client.send(openReq, HttpResponse.BodyHandlers.ofString()).statusCode());

        HttpRequest guiReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();
        HttpResponse<String> guiResp = client.send(guiReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, guiResp.statusCode());
        assertTrue(guiResp.body().contains("\"screen_width\":427"));
        assertTrue(guiResp.body().contains("\"gui_left\":125"));
        assertTrue(guiResp.body().contains("\"tooltip\":\"Toggle Recipe Book\""));
        assertTrue(guiResp.body().contains("\"depth\":0"));

        // 3. Mouse click with shift & scroll
        HttpRequest mouseReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/mouse"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"x\":90,\"y\":125,\"button\":1,\"action\":\"CLICK\",\"shift\":true,\"ctrl\":true,\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> mouseResp = client.send(mouseReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, mouseResp.statusCode());
        assertTrue(mouseResp.body().contains("\"handled\":true"));
        assertTrue(mouseResp.body().contains("\"screen_before\":\"InventoryScreen\""));

        HttpRequest scrollReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/mouse"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"x\":150,\"y\":100,\"action\":\"SCROLL\",\"scroll_delta\":-1.0,\"allow_mutations\":true}"))
            .build();
        HttpResponse<String> scrollResp = client.send(scrollReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, scrollResp.statusCode());
        assertTrue(scrollResp.body().contains("\"handled\":true"));

        // Close GUI
        HttpRequest closeReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/gui/close"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString("{\"allow_mutations\":true}"))
            .build();
        client.send(closeReq, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    public void testGiveAndReadComponentsSnbt() throws Exception {
        String givePayload = "{\"item_id\":\"minecraft:paper\",\"count\":1,\"components_snbt\":\"[minecraft:custom_name='\\\"BridgeFilter\\\"',minecraft:custom_data={prio:5}]\",\"allow_mutations\":true}";
        HttpRequest giveReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/inventory/give"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(givePayload))
            .build();
        HttpResponse<String> giveResp = client.send(giveReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, giveResp.statusCode());

        HttpRequest invReq = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + TEST_PORT + "/api/v1/gameplay/inventory"))
            .header("X-Bridge-Token", TEST_TOKEN)
            .GET()
            .build();
        HttpResponse<String> invResp = client.send(invReq, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, invResp.statusCode());
        assertTrue(invResp.body().contains("\"components_snbt\":"));
        assertTrue(invResp.body().contains("BridgeFilter"));
    }
}
