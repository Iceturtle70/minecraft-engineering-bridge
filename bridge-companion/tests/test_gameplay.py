"""Integration tests for Autonomous Gameplay and Scenario Engine against Java Bridge."""

from __future__ import annotations

from bridge_companion.client import BridgeClient
from bridge_companion.gameplay_engine import GameplayScenarioEngine


def test_gameplay_player_state(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    state = client.get_player_state()
    assert state.in_game is True
    assert state.player is not None
    assert state.player.health == 20.0
    assert state.player.food_level == 20
    assert state.player.position.x == 100.0


def test_gameplay_look_update(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    res = client.set_player_look(yaw=180.0, pitch=-30.0)
    assert res.status == "OK"
    assert res.success is True

    state = client.get_player_state()
    assert abs(state.player.rotation.yaw - 180.0) < 0.1
    assert abs(state.player.rotation.pitch - (-30.0)) < 0.1


def test_gameplay_movement_input(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    initial_x = client.get_player_state().player.position.x

    res = client.apply_player_input(forward=1.0, sprint=True, duration_ms=200)
    assert res.status == "OK"

    final_x = client.get_player_state().player.position.x
    assert final_x > initial_x


def test_gameplay_give_equip_and_eat(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    # 1. Give item
    give_res = client.give_item(
        "minecraft:golden_apple", count=2, custom_name="Test Apple"
    )
    assert give_res.status == "OK"

    # Verify item in main hand
    state = client.get_player_state()
    assert state.player.inventory.main_hand.item_id == "minecraft:golden_apple"
    assert state.player.inventory.main_hand.count == 2

    # 2. Eat item
    eat_res = client.perform_player_action("EAT", hand="MAIN_HAND", duration_ms=1600)
    assert eat_res.status == "OK"

    # Verify post state
    post_state = client.get_player_state()
    assert post_state.player.inventory.main_hand.count == 1
    effect_ids = [e.id for e in post_state.player.active_effects]
    assert "minecraft:regeneration" in effect_ids
    assert "minecraft:absorption" in effect_ids


def test_gameplay_screenshot(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    shot = client.capture_screenshot(filename_prefix="test_capture")
    assert shot.status == "OK"
    assert shot.success is True
    assert shot.width == 1920
    assert shot.height == 1080
    assert "test_capture_" in shot.filename


def test_gameplay_emergency_stop(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    stop_res = client.emergency_stop()
    assert stop_res.status == "OK"
    assert stop_res.emergency_stop is True


def test_e2e_minimal_prototype_scenario(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = GameplayScenarioEngine(client)
    report = engine.run_minimal_prototype_scenario(target_world="Benchmark_Test_World")

    assert report.verdict == "PASS"
    assert report.duration_ms >= 0
    assert len(report.assertions) == 3
    assert all(a["passed"] for a in report.assertions)
    assert report.screenshot is not None
    assert report.screenshot["success"] is True

    # Check markdown serialization
    md = report.to_markdown()
    assert "# Test Report:" in md
    assert "**Verdict:** `PASS`" in md
    assert "Golden Apple Item Consumption" in md


def test_gameplay_capabilities(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    caps = client.get_capabilities()
    assert caps.status == "OK"
    assert caps.total >= 20
    cap_ids = [c.id for c in caps.capabilities]
    assert "player.input.move" in cap_ids
    assert "inventory.equip" in cap_ids
    assert "world.block.mine" in cap_ids
    assert "safety.emergency_stop" in cap_ids


def test_gameplay_gui_lifecycle(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    # Open GUI
    open_res = client.open_gui()
    assert open_res.status == "OK"

    # Query GUI state
    gui_state = client.get_gui_state()
    assert gui_state.has_active_screen is True
    assert "InventoryScreen" in (gui_state.screen_class or "")
    assert gui_state.slot_count == 46
    assert len(gui_state.slots) == 46
    assert len(gui_state.widgets) >= 1

    # Click slot
    slot_res = client.click_gui_slot(slot_id=0, button=0, action_type="PICKUP")
    assert slot_res.status == "OK"

    # Click button
    btn_res = client.click_gui_button(widget_index=0, widget_label="Recipe Book")
    assert btn_res.status == "OK"

    # Write text
    txt_res = client.write_gui_text("search query")
    assert txt_res.status == "OK"

    # Close GUI
    close_res = client.close_gui()
    assert close_res.status == "OK"
    closed_state = client.get_gui_state()
    assert closed_state.has_active_screen is False


def test_gameplay_targeting_and_looking(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    target = client.get_target()
    assert target.target_type == "BLOCK"
    assert target.block_id == "minecraft:cherry_log"

    look_res = client.look_at(x=105.0, y=65.0, z=-200.0)
    assert look_res.status == "OK"


def test_gameplay_block_mine_and_place(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    mine_res = client.mine_block(x=100, y=64, z=-195, duration_ms=250)
    assert mine_res.status == "OK"

    place_res = client.place_block(x=100, y=65, z=-195, face="up")
    assert place_res.status == "OK"


def test_gameplay_accessory_equip(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    client.give_item("minecraft:golden_helmet", count=1, custom_name="Test Crown")
    acc_res = client.equip_accessory(source_slot=0, accessory_slot="hat")
    assert acc_res.status == "OK"


def test_demo_scenario_crown(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = GameplayScenarioEngine(client)
    report = engine.run_cherry_blossom_crown_scenario(target_world="Benchmark_Test_World")
    assert report.verdict == "PASS"
    assert report.scenario_id == "EB-EX-01"
    assert report.screenshot is not None


def test_demo_scenario_medallion(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = GameplayScenarioEngine(client)
    report = engine.run_heart_medallion_scenario(target_world="Benchmark_Test_World")
    assert report.verdict == "PASS"
    assert report.scenario_id == "EB-EX-02"


def test_demo_scenario_magnet(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = GameplayScenarioEngine(client)
    report = engine.run_love_magnet_scenario(target_world="Benchmark_Test_World")
    assert report.verdict == "PASS"
    assert report.scenario_id == "EB-EX-03"


def test_demo_scenario_cloud(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = GameplayScenarioEngine(client)
    report = engine.run_cloud_bottle_scenario(target_world="Benchmark_Test_World")
    assert report.verdict == "PASS"
    assert report.scenario_id == "EB-EX-04"


def test_demo_scenario_rocket(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    engine = GameplayScenarioEngine(client)
    report = engine.run_endless_rocket_scenario(target_world="Benchmark_Test_World")
    assert report.verdict == "PASS"
    assert report.scenario_id == "EB-EX-05"


def test_gameplay_hotbar_select(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    res = client.select_hotbar_slot(slot_index=3)
    assert res.status == "OK"
    assert res.success is True
    state = client.get_player_state()
    assert state.player.inventory.selected_slot == 3


def test_gameplay_chat(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    chat = client.get_chat(limit=10)
    assert chat.count >= 1
    assert any("Welcome to Minecraft Engineering Bridge Testbed!" in m.content for m in chat.messages)


def test_gameplay_press_key(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    # Press K to open screen
    res = client.press_key(key_code=75, key_name="K")
    assert res.status == "OK"
    assert res.success is True
    gui = client.get_gui_state()
    assert gui.has_active_screen is True
    assert gui.screen_class == "org.example.examplebridge.gui.ExampleBridgeScreen"

    # Press ESC to close screen
    res_esc = client.press_key(key_name="ESC")
    assert res_esc.status == "OK"
    assert res_esc.success is True
    gui_closed = client.get_gui_state()
    assert gui_closed.has_active_screen is False


def test_gameplay_interact_block_and_sneak_use(bridge_java_server):
    with BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    ) as client:
        res = client.interact_block(
            104, 64, -200, face="north", hand="MAIN_HAND", sneak=True
        )
        assert res.status == "OK"
        assert res.success is True
        assert res.action == "INTERACT_BLOCK"
        assert res.action_result == "SUCCESS"

        use_res = client.perform_player_action("USE", hand="OFF_HAND", sneak=True)
        assert use_res.status == "OK"
        assert use_res.success is True


def test_gameplay_command_feedback_and_batch_chunking(bridge_java_server):
    with BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    ) as client:
        single = client.execute_command("/time set day")
        assert single.success is True
        assert single.command_success is True
        assert single.command_result == 1
        assert len(single.feedback) >= 1

        cmds = [
            'setblock 1 64 1 minecraft:barrel[facing=up]',
            'tellraw @p "quoted [test]"',
            'setblock 2 64 2 minecraft:chest[facing=north]',
            'fail_command',
            'setblock 3 64 3 minecraft:stone',
        ]
        batch = client.execute_commands_batch(cmds, chunk_size=2, include_feedback=True)
        assert batch.total == 5
        assert batch.succeeded == 4
        assert batch.failed == 1
        assert batch.success is False
        assert batch.stopped_early is False
        assert [r.index for r in batch.results] == [0, 1, 2, 3, 4]
        assert batch.results[3].success is False

        stopped = client.execute_commands_batch(
            ["setblock 1 64 1 minecraft:stone", "fail_cmd", "setblock 2 64 2 minecraft:stone"],
            stop_on_error=True,
            chunk_size=1,
        )
        assert stopped.stopped_early is True
        assert stopped.succeeded == 1
        assert stopped.failed == 1
        assert stopped.total == 3


def test_gameplay_gui_mouse_and_components_snbt(bridge_java_server):
    with BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    ) as client:
        snbt = '[minecraft:custom_name=\'"PriorityFilter"\',minecraft:custom_data={prio:3}]'
        give_res = client.give_item("minecraft:paper", count=1, components_snbt=snbt)
        assert give_res.success is True

        inv = client.get_player_inventory()
        assert inv.main_hand.components_snbt == snbt

        client.open_gui()
        gui = client.get_gui_state()
        assert gui.screen_width == 427
        assert gui.screen_height == 240
        assert gui.gui_left == 125
        assert gui.gui_top == 37
        assert gui.widgets[0].tooltip == "Toggle Recipe Book"
        assert gui.widgets[0].depth == 0

        click_res = client.gui_mouse(90.0, 125.0, button=1, action="CLICK", shift=True, ctrl=True)
        assert click_res.success is True
        assert click_res.handled is True
        assert click_res.screen_before == "InventoryScreen"

        scroll_res = client.gui_mouse(150.0, 100.0, action="SCROLL", scroll_delta=-1.0)
        assert scroll_res.success is True
        assert scroll_res.handled is True

        client.close_gui()



