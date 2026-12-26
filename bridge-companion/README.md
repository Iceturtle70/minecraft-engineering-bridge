# Minecraft Engineering Bridge – Companion Process (5.1.0)

Der **Companion Process** (`bridge-companion` 5.1.0) stellt den Python-Client mit Keep-Alive-Session (`BridgeClient`), den **Live Creative Studio**-Orchestrator (`studio.py` für Shader-, Pack- und Fabric-Mod-Entwicklung inkl. Gradle JDK 21 `remapJar` & JDWP HotSwap), den token-minimalen **9-Tool Router MCP-Server** (mit `<6.5 KB` Schema-Budget, `_compact_dumps` >90%-Kompression, `mc_schema`, `mc_studio` und Opt-in Legacy-Modus via `BRIDGE_MCP_MODE=legacy`), Warm-Standby-Watchdog, Loopback-JDWP HotSwap (`hotswap.py`), Bridge Doctor, Root-Cause/Mixin-Analysen und `bridge-cli` bereit.

---

## Schnellstart

### 1. Umgebung aufsetzen mit `uv`

```powershell
cd .\bridge-companion
uv sync
```

### 2. CLI-Befehle

Der Companion stellt das Kommandozeilenwerkzeug `bridge-cli` bereit:

```powershell
# Bridge-Health abfragen (ohne Token)
uv run bridge-cli --url http://127.0.0.1:28888 health

# Vollständigen Spiel- und Grafikstatus abfragen
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> status

# Geladene Mods filtern
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> mods --filter sodium

# Lokale Welten auflisten
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> worlds

# Automatisch Testwelt betreten (Singleplayer via --world oder -w; niemals Produktivwelten antasten)
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> world-join --world "Engineering_Autonomous_Test_World"

# Server beitreten (Multiplayer via --server)
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> world-join --server "127.0.0.1:25565"

# Welt verlassen (Disconnect zum Hauptmenü)
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> world-leave

> **Hinweis zur Minecraft-Steuerung:** `world-join` und `world-leave` steuern direkt den remappten `LiveMinecraftAdapter` der Mod an (`client.createIntegratedServerLoader().start(...)` bzw. `client.world.disconnect()`). Das Laden erfolgt asynchron auf dem Minecraft-Hauptthread. Der Ladestatus kann mit `status` oder `worlds` überwacht werden (`"is_ready": true` signalisiert vollständige Spielbereitschaft).

# 5-Sekunden-Telemetriesitzung aufnehmen
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> record --duration 5.0 --output ./session_output

# Benchmark ausführen
uv run bridge-cli --url http://127.0.0.1:28888 --token <TOKEN> benchmark --test-id baseline_test --warmup 2.0 --duration 5.0 --reps 3 --output ./benchmarks
```

---

### 3. Python Client (Keep-Alive & Bridge 5.0 / 5.1 Methoden)

```python
from bridge_companion import studio
from bridge_companion.client import BridgeClient

with BridgeClient(base_url="http://127.0.0.1:28888") as client:
    # Atomare Multi-Step-Pipeline inkl. wait_for & auto_rollback
    pipe = client.run_pipeline(
        steps=[
            {"op": "command", "command": "setblock 10 64 10 minecraft:barrel[facing=up]"},
            {"op": "interact_block", "x": 10, "y": 64, "z": 10, "sneak": False},
            {"op": "wait_for", "condition": "screen_open", "timeout_ticks": 20},
            {"op": "gui_act", "selector": "slot:item=minecraft:diamond", "shift": True},
        ],
        checkpoint_box={"min_x": 9, "min_y": 63, "min_z": 9, "max_x": 11, "max_y": 65, "max_z": 11},
        auto_rollback=True,
        compact=True,
    )
    shot = client.capture_screenshot(crop="gui", annotate=True, grid=True)
    mixins = client.inspect_mixins("HandledScreen")
    errors = client.get_live_errors()

    # Bridge 5.1 Live Creative Studio (Shaders, Packs, Image Diff & Mod HotSwap)
    shader = client.get_studio_shader_status()
    ab = studio.run_shader_ab_test(client, project_dir="../minecraft_studio_projects/my_shader")
    cycle = studio.run_mod_dev_cycle("../minecraft_studio_projects/my_mod")
```

---

## Testsuite ausführen

```powershell
# Vollständige Pytest-Suite ausführen (127 Tests, inklusive Java-Server, CLI, Gradle remapJar & JDK 21 JDWP HotSwap)
uv run --no-sync pytest -q

# Linter über das gesamte Companion-Paket prüfen
uv run --no-sync ruff check .
```
