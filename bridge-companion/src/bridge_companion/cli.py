"""Command-line interface for the Minecraft Engineering Bridge Companion."""

from __future__ import annotations

import argparse
import json
import pathlib
import sys

from bridge_companion.benchmark_engine import BenchmarkEngine
from bridge_companion.benchmark_models import BenchmarkConfig
from bridge_companion.client import BridgeClient, BridgeClientError
from bridge_companion.gameplay_engine import GameplayScenarioEngine
from bridge_companion.models import GraphicsUpdateRequest
from bridge_companion.session import TelemetrySession
from bridge_companion.telemetry import NvmlEngine, SystemEngine


def main() -> None:
    if hasattr(sys.stdout, "reconfigure"):
        try:
            sys.stdout.reconfigure(encoding="utf-8")
            sys.stderr.reconfigure(encoding="utf-8")
        except Exception:
            pass

    parser = argparse.ArgumentParser(
        prog="bridge-cli",
        description="Minecraft Engineering Bridge Companion CLI",
    )
    parser.add_argument(
        "--url",
        default="http://127.0.0.1:28888",
        help="Base URL of the Minecraft Bridge HTTP Server (default: http://127.0.0.1:28888)",
    )
    parser.add_argument(
        "--token",
        default=None,
        help="X-Bridge-Token for authenticated requests",
    )

    subparsers = parser.add_subparsers(dest="command", help="Command to execute")

    # health
    subparsers.add_parser("health", help="Check Bridge Mod health status")

    # status
    subparsers.add_parser(
        "status", help="Fetch complete verified Minecraft and Bridge state"
    )

    # mods
    mods_parser = subparsers.add_parser("mods", help="Fetch list of loaded mods")
    mods_parser.add_argument(
        "--query", "-q", default=None, help="Filter query for mod ID or name"
    )

    # telemetry
    subparsers.add_parser(
        "telemetry", help="Capture snapshot of host GPU and CPU telemetry"
    )

    # frametimes
    ft_parser = subparsers.add_parser(
        "frametimes", help="Fetch recent frametimes from Bridge Mod"
    )
    ft_parser.add_argument(
        "--limit",
        type=int,
        default=100,
        help="Number of frames to fetch (default: 100)",
    )

    # record
    record_parser = subparsers.add_parser(
        "record", help="Record synchronized telemetry session"
    )
    record_parser.add_argument(
        "--duration",
        "-d",
        type=float,
        default=5.0,
        help="Duration in seconds (default: 5.0)",
    )
    record_parser.add_argument(
        "--output", "-o", default="./telemetry_output", help="Output directory"
    )

    # benchmark
    bench_parser = subparsers.add_parser(
        "benchmark", help="Automated Benchmark Engine commands"
    )
    bench_sub = bench_parser.add_subparsers(
        dest="bench_command", help="Benchmark action"
    )

    run_bench = bench_sub.add_parser("run", help="Run automated benchmark suite")
    run_bench.add_argument(
        "--test-id", default=None, help="Test ID (default: auto-generated)"
    )
    run_bench.add_argument(
        "--description", default="CLI Benchmark", help="Benchmark description"
    )
    run_bench.add_argument("--hypothesis", default=None, help="Expected hypothesis")
    run_bench.add_argument(
        "--scenario", default="Overworld Standard", help="Scenario description"
    )
    run_bench.add_argument(
        "--duration",
        "-d",
        type=float,
        default=5.0,
        help="Measurement duration in seconds",
    )
    run_bench.add_argument(
        "--warmup", "-w", type=float, default=2.0, help="Warmup duration in seconds"
    )
    run_bench.add_argument(
        "--repetitions", "-r", type=int, default=3, help="Number of repetitions"
    )
    run_bench.add_argument(
        "--enable-jfr",
        action="store_true",
        help="Record JFR profiles during benchmark runs",
    )
    run_bench.add_argument(
        "--output", "-o", default="./benchmark_results", help="Base output directory"
    )
    run_bench.add_argument(
        "--config", "-c", default=None, help="JSON configuration file path"
    )

    # config
    config_parser = subparsers.add_parser(
        "config", help="Controlled Graphics Configuration & Rollback"
    )
    config_sub = config_parser.add_subparsers(
        dest="config_command", help="Config action"
    )

    set_cfg = config_sub.add_parser("set", help="Apply approved graphics setting")
    set_cfg.add_argument(
        "--render-distance", type=int, default=None, help="Render distance (2..32)"
    )
    set_cfg.add_argument(
        "--simulation-distance",
        type=int,
        default=None,
        help="Simulation distance (5..32)",
    )
    set_cfg.add_argument(
        "--vsync",
        type=lambda x: str(x).lower() == "true",
        default=None,
        help="Enable VSync (true/false)",
    )
    set_cfg.add_argument("--max-fps", type=int, default=None, help="Max FPS (0..260)")
    set_cfg.add_argument(
        "--graphics-mode",
        choices=["FAST", "FANCY", "FABULOUS"],
        default=None,
        help="Graphics Mode",
    )
    set_cfg.add_argument(
        "--shader-enabled",
        type=lambda x: str(x).lower() == "true",
        default=None,
        help="Shader on/off",
    )
    set_cfg.add_argument("--shader-pack", default=None, help="Shader pack name")

    config_sub.add_parser("rollback", help="Restore pre-flight graphics snapshot")
    config_sub.add_parser("snapshots", help="List all available pre-flight snapshots")

    # profiler
    prof_parser = subparsers.add_parser("profiler", help="Profiler management (JFR)")
    prof_sub = prof_parser.add_subparsers(dest="prof_command", help="Profiler tool")

    jfr_parser = prof_sub.add_parser("jfr", help="Java Flight Recorder commands")
    jfr_sub = jfr_parser.add_subparsers(dest="jfr_command", help="JFR action")

    jfr_start = jfr_sub.add_parser("start", help="Start JFR recording")
    jfr_start.add_argument("--name", default=None, help="Recording name")
    jfr_start.add_argument(
        "--preset", default="profile", help="Configuration preset (profile/default)"
    )

    jfr_sub.add_parser("stop", help="Stop JFR recording and dump .jfr file")
    jfr_sub.add_parser("status", help="Get current JFR status")

    # diagnostics
    diag_parser = subparsers.add_parser("diagnostics", help="JVM and Mod Diagnostics")
    diag_sub = diag_parser.add_subparsers(dest="diag_command", help="Diagnostic source")
    diag_sub.add_parser("threads", help="Capture JVM thread dump and deadlock analysis")
    diag_sub.add_parser("gc", help="Capture JVM GC and memory pool metrics")
    diag_sub.add_parser("spark", help="Capture spark profiler live statistics")

    # worlds
    subparsers.add_parser(
        "worlds", help="List available local singleplayer worlds/saves"
    )

    # instance (PrismLauncher Lifecycle)
    inst_parser = subparsers.add_parser("instance", help="PrismLauncher test instance lifecycle control")
    inst_sub = inst_parser.add_subparsers(dest="instance_command", help="Instance action")

    inst_start = inst_sub.add_parser("start", help="Start isolated test instance and verify live bridge")
    inst_start.add_argument("--timeout", type=float, default=90.0, help="Max seconds to wait for boot")
    inst_start.add_argument("--world", default="Engineering_Autonomous_Test_World", help="Test world to join")

    inst_stop = inst_sub.add_parser("stop", help="Stop isolated test instance cleanly")
    inst_stop.add_argument("--timeout", type=float, default=8.0, help="Max seconds before force kill")

    inst_sub.add_parser("status", help="Get lifecycle and safety status")

    inst_deploy = inst_sub.add_parser("deploy", help="Deploy newly built JAR into test instance")
    inst_deploy.add_argument("--jar", default=None, help="Path to built JAR")

    inst_sub.add_parser("keybinds", help="Restore standard keybinds in test instance")

    # journal (Persistent Task Journal)
    journal_parser = subparsers.add_parser("journal", help="Persistent task journal for agent state recovery")
    journal_sub = journal_parser.add_subparsers(dest="journal_command", help="Journal action")

    journal_sub.add_parser("status", help="Get current resume point and task progress")

    j_init = journal_sub.add_parser("init", help="Initialize a new testing mission")
    j_init.add_argument("--goal", required=True, help="Testing goal description")
    j_init.add_argument("--steps", required=True, help="Comma-separated step names")

    j_cp = journal_sub.add_parser("checkpoint", help="Record progress on step")
    j_cp.add_argument("--step", required=True, help="Step ID or name")
    j_cp.add_argument("--status", default="PASS", choices=["PASS", "FAILED", "BLOCKED", "IN_PROGRESS"], help="Step status")
    j_cp.add_argument("--error", default=None, help="Error message if failed")

    # world-join
    join_parser = subparsers.add_parser(
        "world-join", help="Automatically join singleplayer world or multiplayer server"
    )
    join_parser.add_argument(
        "--world-name",
        "--world",
        "-w",
        default=None,
        help="Name of singleplayer world to join",
    )
    join_parser.add_argument(
        "--server",
        "-s",
        default=None,
        help="Multiplayer server address (e.g. 127.0.0.1:25565)",
    )
    join_parser.add_argument(
        "--no-wait", action="store_true", help="Do not wait for world readiness"
    )

    # world-leave
    subparsers.add_parser(
        "world-leave", help="Leave current world and disconnect to TitleScreen"
    )

    # gameplay
    game_parser = subparsers.add_parser("gameplay", help="Autonomous Gameplay and Player Control")
    game_sub = game_parser.add_subparsers(dest="game_command", help="Gameplay action")

    game_sub.add_parser("state", help="Get real-time player and world state")
    game_sub.add_parser("inventory", help="Get player inventory and accessories")

    look_parser = game_sub.add_parser("look", help="Set player gaze direction")
    look_parser.add_argument("--yaw", type=float, required=True, help="Yaw angle")
    look_parser.add_argument("--pitch", type=float, required=True, help="Pitch angle")

    input_parser = game_sub.add_parser("input", help="Simulate movement keyboard input")
    input_parser.add_argument("--forward", type=float, default=0.0, help="Forward speed")
    input_parser.add_argument("--sideways", type=float, default=0.0, help="Sideways strafe")
    input_parser.add_argument("--jump", action="store_true", help="Jump key")
    input_parser.add_argument("--sneak", action="store_true", help="Sneak key")
    input_parser.add_argument("--sprint", action="store_true", help="Sprint key")
    input_parser.add_argument("--duration", type=int, default=100, help="Duration in ms")

    action_parser = game_sub.add_parser("action", help="Perform player action")
    action_parser.add_argument("act", choices=["USE", "ATTACK", "EAT", "DROP", "SWAP_HANDS", "DOUBLE_JUMP"], help="Action type")
    action_parser.add_argument("--hand", default="MAIN_HAND", choices=["MAIN_HAND", "OFF_HAND"], help="Hand")
    action_parser.add_argument("--duration", type=int, default=100, help="Duration in ms")

    equip_parser = game_sub.add_parser("equip", help="Equip item to slot")
    equip_parser.add_argument("slot", type=int, help="Source slot index")
    equip_parser.add_argument("--dest", default="MAIN_HAND", help="Destination slot")

    give_parser = game_sub.add_parser("give", help="Grant test item")
    give_parser.add_argument("item_id", help="Item ID (e.g. minecraft:golden_apple)")
    give_parser.add_argument("--count", type=int, default=1, help="Item count")
    give_parser.add_argument("--name", default=None, help="Custom item name")
    give_parser.add_argument("--lore", nargs="*", default=None, help="Lore lines")
    give_parser.add_argument("--custom-data", default=None, help="JSON custom data dict string")

    damage_parser = game_sub.add_parser("damage", help="Inflict authoritative damage on player")
    damage_parser.add_argument("--amount", type=float, default=1.0, help="Damage amount (e.g. 15.0)")
    damage_parser.add_argument("--type", default="generic", help="Damage type: generic, magic, fall")

    health_parser = game_sub.add_parser("health", help="Set player health directly")
    health_parser.add_argument("--set", type=float, required=True, help="Target health value (e.g. 5.0)")

    cmd_parser = game_sub.add_parser("command", help="Execute Minecraft test command")
    cmd_parser.add_argument("cmd", help="Command string")

    shot_parser = game_sub.add_parser("screenshot", help="Capture framebuffer screenshot")
    shot_parser.add_argument("--prefix", default="screenshot", help="Filename prefix")

    game_sub.add_parser("stop", help="Emergency stop: release all keys and halt actions")

    hotbar_parser = game_sub.add_parser("hotbar", help="Select active hotbar slot (0..8)")
    hotbar_parser.add_argument("slot", type=int, help="Hotbar slot index (0..8)")

    # Capabilities command
    game_sub.add_parser("capabilities", help="Query agent capability registry")
    subparsers.add_parser("capabilities", help="Query agent capability registry")

    # GUI subcommands
    game_sub.add_parser("gui", help="Get active GUI state and widgets")
    game_sub.add_parser("gui-open", help="Open player inventory screen")
    game_sub.add_parser("gui-close", help="Close active GUI screen")

    gui_slot_parser = game_sub.add_parser("gui-slot", help="Click slot in active GUI")
    gui_slot_parser.add_argument("slot_id", type=int, help="Slot ID")
    gui_slot_parser.add_argument("--button", type=int, default=0, help="Mouse button (0=left, 1=right)")
    gui_slot_parser.add_argument("--action", default="PICKUP", help="Action type (PICKUP, QUICK_MOVE, etc.)")

    gui_btn_parser = game_sub.add_parser("gui-button", help="Click interactive button/widget in GUI")
    gui_btn_parser.add_argument("--index", type=int, default=-1, help="Widget index")
    gui_btn_parser.add_argument("--label", default=None, help="Widget label")

    gui_text_parser = game_sub.add_parser("gui-text", help="Type text into focused GUI field")
    gui_text_parser.add_argument("text", help="Text to type")

    # World & Target subcommands
    game_sub.add_parser("target", help="Get targeted block or entity under crosshair")

    look_at_parser = game_sub.add_parser("look-at", help="Direct player gaze to world coordinates")
    look_at_parser.add_argument("--x", type=float, required=True, help="Target X")
    look_at_parser.add_argument("--y", type=float, required=True, help="Target Y")
    look_at_parser.add_argument("--z", type=float, required=True, help="Target Z")

    mine_parser = game_sub.add_parser("mine", help="Mine block at coordinates")
    mine_parser.add_argument("--x", type=int, required=True, help="Block X")
    mine_parser.add_argument("--y", type=int, required=True, help="Block Y")
    mine_parser.add_argument("--z", type=int, required=True, help="Block Z")
    mine_parser.add_argument("--duration", type=int, default=500, help="Mining duration in ms")

    place_parser = game_sub.add_parser("place", help="Place held block against target block face")
    place_parser.add_argument("--x", type=int, required=True, help="Block X")
    place_parser.add_argument("--y", type=int, required=True, help="Block Y")
    place_parser.add_argument("--z", type=int, required=True, help="Block Z")
    place_parser.add_argument("--face", default="up", help="Block face")

    acc_parser = game_sub.add_parser("equip-accessory", help="Equip item into accessory/trinket slot")
    acc_parser.add_argument("slot", type=int, help="Source inventory slot index")
    acc_parser.add_argument("--accessory-slot", default="hat", help="Target accessory slot (hat, necklace, belt, charm, etc.)")

    chat_parser = game_sub.add_parser("chat", help="Read recent chat and HUD messages")
    chat_parser.add_argument("--limit", type=int, default=50, help="Max entries to return")
    chat_parser.add_argument("--query", default=None, help="Filter text substring")

    key_parser = game_sub.add_parser("key", help="Simulate client key press")
    key_parser.add_argument("--code", type=int, default=0, help="GLFW key code (e.g. 75 for K, 256 for ESC)")
    key_parser.add_argument("--name", default=None, help="Key name (e.g. K, ESC, ENTER)")
    key_parser.add_argument("--duration", type=int, default=100, help="Press duration in ms")

    scenario_parser = game_sub.add_parser("run-scenario", help="Run automated E2E test scenario")
    scenario_parser.add_argument(
        "--scenario",
        default="prototype",
        choices=["prototype", "crown", "medallion", "magnet", "cloud", "rocket", "all"],
        help="Scenario to execute",
    )
    scenario_parser.add_argument("--world", default="Engineering_Autonomous_Test_World", help="Target test world")
    scenario_parser.add_argument("--output", "-o", default=None, help="Output markdown report file")

    # Perception Command Group
    percep_parser = subparsers.add_parser("perception", help="World Perception & Spatial Intelligence")
    percep_sub = percep_parser.add_subparsers(dest="percep_command")

    p_block = percep_sub.add_parser("block", help="Inspect single block and BlockStates")
    p_block.add_argument("x", type=int)
    p_block.add_argument("y", type=int)
    p_block.add_argument("z", type=int)

    p_region = percep_sub.add_parser("region", help="Scan 3D bounding box")
    p_region.add_argument("min_x", type=int)
    p_region.add_argument("min_y", type=int)
    p_region.add_argument("min_z", type=int)
    p_region.add_argument("max_x", type=int)
    p_region.add_argument("max_y", type=int)
    p_region.add_argument("max_z", type=int)
    p_region.add_argument("--air", action="store_true", help="Include air blocks")
    p_region.add_argument("--limit", type=int, default=1024)
    p_region.add_argument("--offset", type=int, default=0)

    p_search = percep_sub.add_parser("search", help="Search blocks by ID")
    p_search.add_argument("block_id", help="Target block registry ID (e.g. minecraft:chest)")
    p_search.add_argument("--x", type=int, default=0)
    p_search.add_argument("--y", type=int, default=64)
    p_search.add_argument("--z", type=int, default=0)
    p_search.add_argument("--radius", type=int, default=16)
    p_search.add_argument("--limit", type=int, default=64)

    p_watch = percep_sub.add_parser("watch", help="Watch coordinates for block changes")
    p_watch.add_argument("x", type=int)
    p_watch.add_argument("y", type=int)
    p_watch.add_argument("z", type=int)
    p_watch.add_argument("--action", default="CHECK", choices=["REGISTER", "CHECK", "UNREGISTER"])

    p_container = percep_sub.add_parser("container", help="Inspect container / block entity")
    p_container.add_argument("x", type=int)
    p_container.add_argument("y", type=int)
    p_container.add_argument("z", type=int)

    p_entities = percep_sub.add_parser("entities", help="Scan entities within radius")
    p_entities.add_argument("--radius", type=float, default=32.0)
    p_entities.add_argument("--category", default=None)
    p_entities.add_argument("--type", default=None)

    p_entity = percep_sub.add_parser("entity", help="Inspect single entity by UUID")
    p_entity.add_argument("uuid", help="Entity UUID")

    p_track = percep_sub.add_parser("track", help="Track entity state and motion")
    p_track.add_argument("uuid", help="Entity UUID")

    percep_sub.add_parser("player", help="Read player spatial perception, look vector, crosshair")

    p_spatial = percep_sub.add_parser("spatial", help="Query spatial occupancy and walkability")
    p_spatial.add_argument("x", type=int)
    p_spatial.add_argument("y", type=int)
    p_spatial.add_argument("z", type=int)
    p_spatial.add_argument("--radius", type=int, default=8)

    p_raycast = percep_sub.add_parser("raycast", help="Perform 3D raycast")
    p_raycast.add_argument("--max-distance", type=float, default=20.0)
    p_raycast.add_argument("--include-fluids", action="store_true")

    p_nav = percep_sub.add_parser("nav", help="Inspect walkability and path to destination")
    p_nav.add_argument("dest_x", type=float)
    p_nav.add_argument("dest_y", type=float)
    p_nav.add_argument("dest_z", type=float)

    p_snap = percep_sub.add_parser("snapshot", help="Capture observation snapshot of region")
    p_snap.add_argument("min_x", type=int)
    p_snap.add_argument("min_y", type=int)
    p_snap.add_argument("min_z", type=int)
    p_snap.add_argument("max_x", type=int)
    p_snap.add_argument("max_y", type=int)
    p_snap.add_argument("max_z", type=int)
    p_snap.add_argument("--id", default=None)

    p_diff = percep_sub.add_parser("diff", help="Diff snapshots")
    p_diff.add_argument("base_id", help="Base snapshot ID")
    p_diff.add_argument("--target-id", default=None, help="Target snapshot ID (defaults to current world)")

    p_suite = percep_sub.add_parser("test-suite", help="Execute complete 14-scenario World Perception Test Suite")
    p_suite.add_argument("--world", default="Benchmark_Test_World", help="Target test world")
    p_suite.add_argument("--output", "-o", default=None, help="Path to write Markdown report")

    # Register tracing & event subcommands on the diagnostics parser above

    d_events = diag_sub.add_parser("events", help="Query recorded events ring buffer")
    d_events.add_argument("--type", default=None, help="Filter event type")
    d_events.add_argument("--correlation-id", default=None, help="Filter correlation ID")
    d_events.add_argument("--since-tick", type=int, default=None, help="Only events since tick")
    d_events.add_argument("--limit", type=int, default=100, help="Max events")

    d_packets = diag_sub.add_parser("packets", help="Query packet trace ring buffer")
    d_packets.add_argument("--direction", default=None, help="CLIENTBOUND or SERVERBOUND")
    d_packets.add_argument("--type", default=None, help="Filter packet class name")
    d_packets.add_argument("--limit", type=int, default=100, help="Max packets")

    d_pconfig = diag_sub.add_parser("packet-config", help="Configure packet tracing")
    d_pconfig.add_argument("--enable", action="store_true", help="Enable packet tracing")
    d_pconfig.add_argument("--disable", action="store_true", help="Disable packet tracing")

    d_ticks = diag_sub.add_parser("ticks", help="Query tick diagnostics and MSPT/TPS")
    d_ticks.add_argument("--samples", type=int, default=60, help="Number of tick samples")

    d_tbegin = diag_sub.add_parser("trace-begin", help="Begin mod interaction trace")
    d_tbegin.add_argument("trace_id", help="Trace session identifier")
    d_tbegin.add_argument("action", help="Action name")
    d_tbegin.add_argument("--held", default=None, help="Held item ID")
    d_tbegin.add_argument("--target", default=None, help="Target block ID")

    d_tend = diag_sub.add_parser("trace-end", help="End mod interaction trace")
    d_tend.add_argument("trace_id", help="Trace session identifier")

    # Inspection Command Group
    insp_parser = subparsers.add_parser("inspect", help="Data Components & Registry Inspection")
    insp_sub = insp_parser.add_subparsers(dest="insp_command")

    i_item = insp_sub.add_parser("item", help="Inspect item 1.21.1 Data Components")
    i_item.add_argument("--slot", default="MAIN_HAND", help="Slot name or index")
    i_item.add_argument("--container-slot", type=int, default=None, help="Container slot index")
    i_item.add_argument("--cx", type=int, default=None, help="Container block X")
    i_item.add_argument("--cy", type=int, default=None, help="Container block Y")
    i_item.add_argument("--cz", type=int, default=None, help="Container block Z")

    i_diff = insp_sub.add_parser("item-diff", help="Diff two item stacks")
    i_diff.add_argument("--base", default="MAIN_HAND", help="Base slot")
    i_diff.add_argument("--target", default="OFF_HAND", help="Target slot")

    i_reg = insp_sub.add_parser("registry", help="Query dynamic Minecraft registry")
    i_reg.add_argument("--id", default="minecraft:item", help="Registry ID")
    i_reg.add_argument("--namespace", default=None, help="Namespace filter")
    i_reg.add_argument("--search", default=None, help="Search filter")
    i_reg.add_argument("--offset", type=int, default=0, help="Pagination offset")
    i_reg.add_argument("--limit", type=int, default=50, help="Page limit")

    i_tag = insp_sub.add_parser("tag", help="Query registry tag members")
    i_tag.add_argument("--id", default="minecraft:item", help="Registry ID")
    i_tag.add_argument("--tag", default="minecraft:axes", help="Tag ID")

    # Testing Command Group
    test_parser = subparsers.add_parser("testing", help="Deterministic Automated Test Harness")
    test_sub = test_parser.add_subparsers(dest="test_command")

    t_setup = test_sub.add_parser("fixture-setup", help="Setup deterministic test fixture")
    t_setup.add_argument("--id", default="fixture_cli", help="Fixture identifier")
    t_setup.add_argument("--health", type=float, default=None, help="Player health")
    t_setup.add_argument("--hunger", type=int, default=None, help="Player hunger")
    t_setup.add_argument("--clear-inv", action="store_true", help="Clear player inventory")

    t_cleanup = test_sub.add_parser("fixture-cleanup", help="Cleanup test fixture")
    t_cleanup.add_argument("--id", default="fixture_cli", help="Fixture identifier")

    t_assert = test_sub.add_parser("assert", help="Evaluate deterministic assertion")
    t_assert.add_argument("target", help="Assertion target (e.g. player.health)")
    t_assert.add_argument("expected", help="Expected value string")
    t_assert.add_argument("--type", default="STATE", help="Assertion type")
    t_assert.add_argument("--op", default="EQUALS", help="Comparison operator")

    t_snap = test_sub.add_parser("snapshot", help="Capture temporal state snapshot")
    t_snap.add_argument("--id", default=None, help="Snapshot identifier")

    t_hist = test_sub.add_parser("history", help="Query temporal history timeline")
    t_hist.add_argument("--since-tick", type=int, default=None, help="Since tick")
    t_hist.add_argument("--limit", type=int, default=50, help="Limit")

    args = parser.parse_args()

    if not args.command:
        parser.print_help()
        sys.exit(1)

    client = BridgeClient(base_url=args.url, token=args.token)

    try:
        if args.command == "instance":
            from bridge_companion import lifecycle

            if args.instance_command == "start":
                res = lifecycle.start_test_instance(
                    timeout_seconds=args.timeout, join_world=args.world
                )
                print(json.dumps(res, indent=2))
            elif args.instance_command == "stop":
                res = lifecycle.stop_test_instance(timeout_seconds=args.timeout)
                print(json.dumps(res, indent=2))
            elif args.instance_command == "status":
                res = lifecycle.get_lifecycle_status()
                print(json.dumps(res, indent=2))
            elif args.instance_command == "deploy":
                jar_path = pathlib.Path(args.jar) if args.jar else None
                target, sha = lifecycle.deploy_mod_to_test_instance(built_jar=jar_path)
                print(json.dumps({"deployed_jar": str(target), "sha256": sha}, indent=2))
            elif args.instance_command == "keybinds":
                updated = lifecycle.ensure_test_keybinds()
                print(json.dumps({"updated": updated}, indent=2))
            else:
                inst_parser.print_help()

        elif args.command == "journal":
            from bridge_companion.task_journal import TaskJournal

            journal = TaskJournal()
            if args.journal_command == "status":
                print(json.dumps(journal.get_resume_point(), indent=2))
            elif args.journal_command == "init":
                steps = [s.strip() for s in args.steps.split(",") if s.strip()]
                data = journal.init_task(goal=args.goal, steps=steps)
                print(json.dumps(data.model_dump(), indent=2))
            elif args.journal_command == "checkpoint":
                data = journal.record_step_result(
                    step_id_or_name=args.step, status=args.status, error=args.error
                )
                print(json.dumps(data.model_dump(), indent=2))
            else:
                journal_parser.print_help()

        elif args.command == "health":
            health = client.get_health()
            print(json.dumps(health.model_dump(), indent=2))

        elif args.command == "status":
            status = client.get_status()
            print(json.dumps(status.model_dump(), indent=2))

        elif args.command == "mods":
            mods = client.get_mods(query=args.query)
            print(json.dumps(mods.model_dump(), indent=2))

        elif args.command == "frametimes":
            ft = client.get_frametimes(limit=args.limit)
            print(json.dumps(ft.model_dump(), indent=2))

        elif args.command == "telemetry":
            nvml = NvmlEngine()
            gpu_sample = nvml.sample()
            cpu_sample = SystemEngine.sample()
            nvml.close()

            output = {
                "gpu": gpu_sample.model_dump() if gpu_sample else None,
                "cpu": cpu_sample.model_dump(),
            }
            print(json.dumps(output, indent=2))

        elif args.command == "record":
            out_dir = pathlib.Path(args.output)
            session = TelemetrySession(client=client, output_dir=out_dir)
            summary = session.record(duration_seconds=args.duration)
            print(json.dumps(summary.model_dump(), indent=2))

        elif args.command == "benchmark":
            if args.bench_command == "run":
                if args.config:
                    cfg_path = pathlib.Path(args.config)
                    config = BenchmarkConfig.model_validate_json(
                        cfg_path.read_text(encoding="utf-8")
                    )
                else:
                    test_id = args.test_id or f"bench-{int(sys.modules['time'].time())}"
                    config = BenchmarkConfig(
                        test_id=test_id,
                        description=args.description,
                        hypothesis=args.hypothesis,
                        target_scenario=args.scenario,
                        warmup_seconds=args.warmup,
                        measurement_seconds=args.duration,
                        repetitions=args.repetitions,
                        enable_jfr=args.enable_jfr,
                    )

                engine = BenchmarkEngine(
                    client=client, output_base_dir=pathlib.Path(args.output)
                )
                report = engine.run(config)
                print(json.dumps(report.model_dump(), indent=2))
            else:
                bench_parser.print_help()

        elif args.command == "config":
            if args.config_command == "set":
                req = GraphicsUpdateRequest(
                    render_distance=args.render_distance,
                    simulation_distance=args.simulation_distance,
                    vsync=args.vsync,
                    max_fps=args.max_fps,
                    graphics_mode=args.graphics_mode,
                    shader_enabled=args.shader_enabled,
                    shader_pack=args.shader_pack,
                )
                cmd_resp = client.update_graphics(req)
                print(json.dumps(cmd_resp.model_dump(), indent=2))

            elif args.config_command == "rollback":
                rb_resp = client.rollback_graphics()
                print(json.dumps(rb_resp, indent=2))

            elif args.config_command == "snapshots":
                snaps_resp = client.get_snapshots()
                print(json.dumps(snaps_resp, indent=2))

            else:
                config_parser.print_help()

        elif args.command == "profiler":
            if args.prof_command == "jfr":
                if args.jfr_command == "start":
                    res = client.start_jfr(name=args.name, preset=args.preset)
                    print(json.dumps(res, indent=2))
                elif args.jfr_command == "stop":
                    res = client.stop_jfr()
                    print(json.dumps(res, indent=2))
                elif args.jfr_command == "status":
                    res = client.get_jfr_status()
                    print(json.dumps(res, indent=2))
                else:
                    jfr_parser.print_help()
            else:
                prof_parser.print_help()

        elif args.command == "worlds":
            worlds = client.get_worlds()
            print(json.dumps(worlds.model_dump(), indent=2))

        elif args.command == "world-join":
            resp = client.join_world(
                world_name=args.world_name,
                server_address=args.server,
                wait_for_ready=not args.no_wait,
            )
            print(json.dumps(resp.model_dump(), indent=2))

        elif args.command == "world-leave":
            resp = client.leave_world()
            print(json.dumps(resp.model_dump(), indent=2))

        elif args.command == "capabilities":
            caps = client.get_capabilities()
            print(json.dumps(caps.model_dump(), indent=2))

        elif args.command == "gameplay":
            if args.game_command == "state":
                state = client.get_player_state()
                print(json.dumps(state.model_dump(), indent=2))
            elif args.game_command == "inventory":
                inv = client.get_player_inventory()
                print(json.dumps(inv.model_dump(), indent=2))
            elif args.game_command == "look":
                res = client.set_player_look(yaw=args.yaw, pitch=args.pitch)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "input":
                res = client.apply_player_input(
                    forward=args.forward,
                    sideways=args.sideways,
                    jump=args.jump,
                    sneak=args.sneak,
                    sprint=args.sprint,
                    duration_ms=args.duration,
                )
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "action":
                res = client.perform_player_action(
                    action=args.act,
                    hand=args.hand,
                    duration_ms=args.duration,
                )
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "equip":
                res = client.equip_item(source_slot=args.slot, destination=args.dest)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "give":
                custom_data_dict = json.loads(args.custom_data) if args.custom_data else None
                res = client.give_item(
                    item_id=args.item_id,
                    count=args.count,
                    custom_name=args.name,
                    lore=args.lore,
                    custom_data=custom_data_dict,
                )
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "damage":
                res = client.damage_player(amount=args.amount, damage_type=args.type)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "health":
                res = client.set_player_health(health=args.set)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "hotbar":
                res = client.select_hotbar_slot(slot_index=args.slot)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "command":
                res = client.execute_command(command=args.cmd)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "screenshot":
                res = client.capture_screenshot(filename_prefix=args.prefix)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "stop":
                res = client.emergency_stop()
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "capabilities" or args.command == "capabilities":
                caps = client.get_capabilities()
                print(json.dumps(caps.model_dump(), indent=2))
            elif args.game_command == "gui":
                gui = client.get_gui_state()
                print(json.dumps(gui.model_dump(), indent=2))
            elif args.game_command == "gui-open":
                res = client.open_gui()
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "gui-close":
                res = client.close_gui()
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "gui-slot":
                res = client.click_gui_slot(slot_id=args.slot_id, button=args.button, action_type=args.action)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "gui-button":
                res = client.click_gui_button(widget_index=args.index, widget_label=args.label)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "gui-text":
                res = client.write_gui_text(text=args.text)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "target":
                target = client.get_target()
                print(json.dumps(target.model_dump(), indent=2))
            elif args.game_command == "look-at":
                res = client.look_at(x=args.x, y=args.y, z=args.z)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "mine":
                res = client.mine_block(x=args.x, y=args.y, z=args.z, duration_ms=args.duration)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "place":
                res = client.place_block(x=args.x, y=args.y, z=args.z, face=args.face)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "equip-accessory":
                res = client.equip_accessory(source_slot=args.slot, accessory_slot=args.accessory_slot)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "chat":
                chat = client.get_chat(limit=args.limit, query=args.query)
                print(json.dumps(chat.model_dump(), indent=2))
            elif args.game_command == "key":
                res = client.press_key(key_code=args.code, key_name=args.name, duration_ms=args.duration)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "hotbar":
                res = client.select_hotbar_slot(slot_index=args.slot)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.game_command == "run-scenario":
                engine = GameplayScenarioEngine(client)
                target_scen = getattr(args, "scenario", "prototype")
                if target_scen == "crown":
                    reports = [engine.run_cherry_blossom_crown_scenario(target_world=args.world)]
                elif target_scen == "medallion":
                    reports = [engine.run_heart_medallion_scenario(target_world=args.world)]
                elif target_scen == "magnet":
                    reports = [engine.run_love_magnet_scenario(target_world=args.world)]
                elif target_scen == "cloud":
                    reports = [engine.run_cloud_bottle_scenario(target_world=args.world)]
                elif target_scen == "rocket":
                    reports = [engine.run_endless_rocket_scenario(target_world=args.world)]
                elif target_scen == "all":
                    reports = engine.run_all_demo_scenarios(target_world=args.world)
                else:
                    reports = [engine.run_minimal_prototype_scenario(target_world=args.world)]

                md_full = "\n\n---\n\n".join(r.to_markdown() for r in reports)
                print(md_full)
                if args.output:
                    pathlib.Path(args.output).write_text(md_full, encoding="utf-8")
                    print(f"\nSaved scenario report(s) to {args.output}")
            else:
                game_parser.print_help()

        elif args.command == "perception":
            if args.percep_command == "block":
                res = client.inspect_block(x=args.x, y=args.y, z=args.z)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "region":
                res = client.scan_region(
                    min_x=args.min_x, min_y=args.min_y, min_z=args.min_z,
                    max_x=args.max_x, max_y=args.max_y, max_z=args.max_z,
                    include_air=args.air, offset=args.offset, limit=args.limit,
                )
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "search":
                res = client.search_blocks(
                    origin_x=args.x, origin_y=args.y, origin_z=args.z,
                    radius=args.radius, block_id=args.block_id, limit=args.limit,
                )
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "watch":
                res = client.watch_block(x=args.x, y=args.y, z=args.z, action=args.action)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "container":
                res = client.inspect_container(x=args.x, y=args.y, z=args.z)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "entities":
                res = client.scan_entities(radius=args.radius, category=args.category, entity_type=args.type)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "entity":
                res = client.inspect_entity(uuid=args.uuid)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "track":
                res = client.track_entity(uuid=args.uuid)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "player":
                res = client.get_player_perception()
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "spatial":
                res = client.query_spatial(origin_x=args.x, origin_y=args.y, origin_z=args.z, radius=args.radius)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "raycast":
                res = client.query_raycast(max_distance=args.max_distance, include_fluids=args.include_fluids)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "nav":
                res = client.inspect_navigation(dest_x=args.dest_x, dest_y=args.dest_y, dest_z=args.dest_z)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "snapshot":
                res = client.create_observation_snapshot(
                    min_x=args.min_x, min_y=args.min_y, min_z=args.min_z,
                    max_x=args.max_x, max_y=args.max_y, max_z=args.max_z,
                    custom_id=args.id,
                )
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "diff":
                res = client.diff_observation_snapshots(base_snapshot_id=args.base_id, target_snapshot_id=args.target_id)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.percep_command == "test-suite":
                from bridge_companion.world_perception_engine import WorldPerceptionScenarioEngine

                engine = WorldPerceptionScenarioEngine(client)
                report = engine.run_all(test_world=args.world)
                md = report.to_markdown()
                print(md)
                if args.output:
                    pathlib.Path(args.output).write_text(md, encoding="utf-8")
                    print(f"\nSaved test report to {args.output}")
            else:
                percep_parser.print_help()

        elif args.command == "diagnostics":
            if args.diag_command == "threads":
                res = client.get_threads_diagnostics()
                print(json.dumps(res, indent=2))
            elif args.diag_command == "gc":
                res = client.get_gc_diagnostics()
                print(json.dumps(res, indent=2))
            elif args.diag_command == "spark":
                res = client.get_spark_diagnostics()
                print(json.dumps(res, indent=2))
            elif args.diag_command == "events":
                res = client.query_events(event_type=args.type, correlation_id=args.correlation_id, since_tick=args.since_tick, limit=args.limit)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.diag_command == "packets":
                res = client.query_packets(direction=args.direction, packet_type=args.type, limit=args.limit)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.diag_command == "packet-config":
                en = True if args.enable else not args.disable
                res = client.set_packet_tracing(enabled=en)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.diag_command == "ticks":
                res = client.get_tick_diagnostics(samples=args.samples)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.diag_command == "trace-begin":
                res = client.begin_mod_trace(trace_id=args.trace_id, action_name=args.action, held_item=args.held, target_block=args.target)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.diag_command == "trace-end":
                res = client.end_mod_trace(trace_id=args.trace_id)
                print(json.dumps(res.model_dump(), indent=2))
            else:
                diag_parser.print_help()

        elif args.command == "inspect":
            if args.insp_command == "item":
                res = client.inspect_item(target_slot=args.slot, container_slot=args.container_slot, container_x=args.cx, container_y=args.cy, container_z=args.cz)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.insp_command == "item-diff":
                res = client.diff_item_stacks(base_slot=args.base, target_slot=args.target)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.insp_command == "registry":
                res = client.query_registry(registry_id=args.id, namespace_filter=args.namespace, search_filter=args.search, offset=args.offset, limit=args.limit)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.insp_command == "tag":
                res = client.query_tag(registry_id=args.id, tag_id=args.tag)
                print(json.dumps(res.model_dump(), indent=2))
            else:
                insp_parser.print_help()

        elif args.command == "testing":
            if args.test_command == "fixture-setup":
                from bridge_companion.testing_models import TestFixtureSetupRequest
                req = TestFixtureSetupRequest(fixture_id=args.id, player_health=args.health, player_hunger=args.hunger, clear_inventory=args.clear_inv if args.clear_inv else None)
                res = client.setup_test_fixture(req)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.test_command == "fixture-cleanup":
                from bridge_companion.testing_models import TestFixtureCleanupRequest
                req = TestFixtureCleanupRequest(fixture_id=args.id)
                res = client.cleanup_test_fixture(req)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.test_command == "assert":
                from bridge_companion.testing_models import AssertionRequest
                req = AssertionRequest(assertion_type=args.type, target=args.target, expected_value=args.expected, comparison_op=args.op)
                res = client.evaluate_assertion(req)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.test_command == "snapshot":
                res = client.capture_temporal_snapshot(snapshot_id=args.id)
                print(json.dumps(res.model_dump(), indent=2))
            elif args.test_command == "history":
                res = client.get_temporal_history(since_tick=args.since_tick, limit=args.limit)
                print(json.dumps(res.model_dump(), indent=2))
            else:
                test_parser.print_help()

    except BridgeClientError as e:
        print(f"Error: {e}", file=sys.stderr)
        sys.exit(1)


if __name__ == "__main__":
    main()
