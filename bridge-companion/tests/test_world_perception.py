"""Integration and unit tests for World Perception & Spatial Intelligence Engine 3.0."""

from __future__ import annotations

from bridge_companion.client import BridgeClient
from bridge_companion.hybrid_perception import HybridVisualStructuralPerceiver
from bridge_companion.spatial_intelligence import VoxelWorldMap
from bridge_companion.world_perception_engine import WorldPerceptionScenarioEngine


def test_client_block_inspect(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    block = client.inspect_block(102, 64, -200)

    assert block.block_id == "minecraft:oak_stairs"
    assert block.properties["facing"] == "north"
    assert block.properties["half"] == "bottom"
    assert block.properties["shape"] == "straight"
    assert block.solid is True
    assert block.metadata.status == "VERIFIED"


def test_client_door_inspection(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    closed = client.inspect_block(103, 64, -200)
    assert closed.block_id == "minecraft:oak_door"
    assert closed.properties["open"] == "false"

    opened = client.inspect_block(103, 64, -199)
    assert opened.block_id == "minecraft:oak_door"
    assert opened.properties["open"] == "true"


def test_client_container_inspect(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    # Chest
    chest = client.inspect_container(104, 64, -200)
    assert chest.block_entity_type == "minecraft:chest"
    assert chest.size == 27
    diamond_slot = next(s for s in chest.slots if s.item_id == "minecraft:diamond")
    assert diamond_slot.count == 3
    assert diamond_slot.custom_name == "Shiny Gem"

    # Furnace
    furnace = client.inspect_container(105, 64, -200)
    assert furnace.block_entity_type == "minecraft:furnace"
    assert furnace.cook_time == 50
    assert furnace.cook_time_total == 200
    assert furnace.burn_time == 120
    assert furnace.fuel_time == 1600


def test_client_entity_scan_and_track(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    scan = client.scan_entities(radius=40.0)
    assert scan.total_found >= 2
    types = [e.entity_type for e in scan.entities]
    assert "minecraft:zombie" in types
    assert "minecraft:item" in types

    # Single inspection
    zombie = client.inspect_entity("11111111-2222-3333-4444-555555555555")
    assert zombie.entity_type == "minecraft:zombie"
    assert zombie.health == 20.0
    assert zombie.main_hand.item_id == "minecraft:iron_sword"

    # Motion tracking
    track = client.track_entity("11111111-2222-3333-4444-555555555555")
    assert track.tracked is True
    assert track.is_alive is True
    assert track.position.x == 105.0


def test_client_dropped_item(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    scan = client.scan_entities(category="ITEM", radius=30.0)
    assert scan.total_found >= 1
    item_ent = scan.entities[0]
    assert item_ent.dropped_item is not None
    assert item_ent.dropped_item.item_id == "minecraft:golden_apple"
    assert item_ent.dropped_item.count == 5


def test_client_player_perception(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    p = client.get_player_perception()
    assert isinstance(p.position.x, (int, float))
    assert isinstance(p.position.y, (int, float))
    assert isinstance(p.position.z, (int, float))
    assert p.interaction_reach == 4.5
    assert p.attack_reach == 3.0
    assert p.crosshair_target is not None
    assert p.metadata.status == "VERIFIED"


def test_client_region_scan_and_pagination(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    scan = client.scan_region(
        min_x=100, min_y=63, min_z=-205, max_x=106, max_y=65, max_z=-195,
        include_air=False, offset=0, limit=10,
    )
    assert scan.returned_count == 10
    assert scan.has_more is True
    assert scan.next_offset == 10
    assert scan.metadata.status == "VERIFIED"


def test_client_block_watch(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    # Register watch on (108, 63, -200)
    reg = client.watch_block(108, 63, -200, action="REGISTER")
    assert reg.has_changed is False
    assert reg.current_block_id == "minecraft:grass_block"

    # Mine block
    client.mine_block(108, 63, -200, duration_ms=500)

    # Check watch
    check = client.watch_block(108, 63, -200, action="CHECK")
    assert check.has_changed is True
    assert check.previous_block_id == "minecraft:grass_block"
    assert check.current_block_id == "minecraft:air"


def test_client_spatial_and_navigation(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    spatial = client.query_spatial(origin_x=100, origin_y=64, origin_z=-200, radius=4, check_walkable=True)
    assert spatial.solid_count > 0
    assert len(spatial.nodes) > 0

    nav = client.inspect_navigation(dest_x=105.0, dest_y=64.0, dest_z=-200.0, start_x=100.0, start_y=64.0, start_z=-200.0)
    assert nav.path_found is True
    assert len(nav.waypoints) >= 2


def test_client_observation_snapshot_and_diff(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])

    snap = client.create_observation_snapshot(100, 63, -202, 106, 66, -198, custom_id="py_snap_1")
    assert snap.snapshot_id == "py_snap_1"
    assert snap.block_count > 0

    # Place cobblestone block
    client.place_block(101, 64, -200, face="UP")

    diff = client.diff_observation_snapshots(base_snapshot_id="py_snap_1")
    assert diff.base_snapshot_id == "py_snap_1"
    assert diff.modified_blocks_count >= 1 or diff.added_blocks_count >= 1


def test_client_unloaded_chunk(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    block = client.inspect_block(50000, 64, 50000)
    assert block.metadata.status == "NOT_LOADED"
    assert block.chunk_location.loaded is False


def test_voxel_world_map_local():
    vmap = VoxelWorldMap()
    # Simulate terrain
    from bridge_companion.perception_models import BlockInspection, Position3D

    floor = BlockInspection(position=Position3D(x=10, y=63, z=10), block_id="minecraft:stone", solid=True)
    air_feet = BlockInspection(position=Position3D(x=10, y=64, z=10), block_id="minecraft:air", solid=False)
    air_head = BlockInspection(position=Position3D(x=10, y=65, z=10), block_id="minecraft:air", solid=False)

    vmap.update_block(floor)
    vmap.update_block(air_feet)
    vmap.update_block(air_head)

    assert vmap.is_solid(10, 63, 10) is True
    assert vmap.is_walkable(10, 64, 10) is True

    path = vmap.find_path((10, 64, 10), (14, 64, 10))
    assert path is not None
    assert len(path) >= 2


def test_hybrid_visual_structural_perception():
    from bridge_companion.perception_models import BlockInspection, Position3D

    blocks = [
        BlockInspection(position=Position3D(x=10, y=64, z=10), block_id="minecraft:oak_door", solid=False, properties={"open": "true"}),
        BlockInspection(position=Position3D(x=10, y=64, z=11), block_id="minecraft:oak_planks", solid=True),
        BlockInspection(position=Position3D(x=10, y=64, z=12), block_id="minecraft:chest", solid=True),
    ]

    res = HybridVisualStructuralPerceiver.analyze(
        screenshot=None,
        player_perception=None,
        observed_blocks=blocks,
    )
    labels = [i.label for i in res.derived_interpretations]
    assert "wooden_shelter" in labels
    assert "storage_area" in labels
    assert "GROUND_TRUTH_ISOLATION" in res.boundary_disclaimer


def test_world_perception_14_scenarios_suite(bridge_java_server):
    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])
    engine = WorldPerceptionScenarioEngine(client)

    report = engine.run_all(test_world="Benchmark_Test_World")
    assert report.total_scenarios == 14
    assert report.passed == 14
    assert report.failed == 0
    assert report.not_verified == 0

    md = report.to_markdown()
    assert "# World Perception & Spatial Intelligence Engine — Verification Report" in md
    assert "14/14 PASS" in md


def test_client_transfer_api_and_block_entity_nbt(bridge_java_server):
    with BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    ) as client:
        storage = client.inspect_container(109, 64, -200, side="east", include_nbt=True)
        assert storage.block_entity_type == "toms_storage:inventory_connector"
        assert storage.storage_source == "FABRIC_TRANSFER_API"
        assert storage.storage_side == "east"
        assert storage.size == 288
        assert len(storage.slots) == 2
        assert storage.nbt is not None

        beacon = client.inspect_block_entity(107, 64, -200)
        assert beacon.metadata.status == "VERIFIED"
        assert beacon.block_entity_type == "minecraft:beacon"
        assert beacon.storage_source == "BLOCK_ENTITY_ONLY"
        assert beacon.nbt_snbt is not None
        assert beacon.nbt is not None
        assert beacon.nbt["Levels"] == 4
