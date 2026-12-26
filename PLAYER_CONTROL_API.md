# Minecraft Engineering Bridge 5.1.0 — Player & World Control API Specification

Alle Anfragen erfolgen über HTTP an `http://127.0.0.1:28888`.
Jeder Endpunkt erfordert den Header:
`X-Bridge-Token: <SESSION_TOKEN>`

Mutierende Aktionen erfordern zusätzlich das JSON-Feld:
`"allow_mutations": true` (Standard in `BridgeClient`)

---

## 1. Übersicht der Endpunkte

| Methode | Pfad | Beschreibung | Typ |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/v1/gameplay/state` | Vollständiger Spieler- und Weltzustand (`?non_empty`, `?compact`, `?fields`, `?since_rev`) | Lesend |
| `POST` | `/api/v1/gameplay/look` | Blickrichtung (Yaw/Pitch oder `look_at`) anpassen | Mutierend |
| `POST` | `/api/v1/gameplay/input` | Bewegung und Tastenbetätigung auslösen | Mutierend |
| `POST` | `/api/v1/gameplay/action` | Spielerinteraktion (`USE` wie `doItemUse()`, `ATTACK`, `EAT`, etc., inkl. `sneak`) | Mutierend |
| `POST` | `/api/v1/gameplay/block/interact` | Direkter Block-Rechtsklick mit `face`, `hand`, `sneak`, `inside_block` | Mutierend |
| `GET` | `/api/v1/gameplay/inventory` | Inventar- & Ausrüstungsübersicht (`components_snbt`, `?non_empty`, `?compact`, `?since_rev`) | Lesend |
| `POST` | `/api/v1/gameplay/inventory/equip` | Item in Slot / Hotbar ausrüsten | Mutierend |
| `POST` | `/api/v1/gameplay/inventory/give` | Item vergeben inkl. optionaler `custom_name`, `lore`, `custom_data`, `components_snbt` | Mutierend |
| `GET` | `/api/v1/gameplay/gui` | Aktiver Screen inkl. `screen_type`, `gui_left`/`gui_top`, rekursiver Widgets, Tooltips, Slots & `?since_rev` | Lesend |
| `POST` | `/api/v1/gameplay/gui/act` | Semantische GUI-Aktion (`tooltip~=`, `text~=`, `widget:index=`, `slot:item=`, `slot:`, `xy:`) inkl. `slot_deltas` | Mutierend |
| `POST` | `/api/v1/gameplay/gui/mouse` | Koordinaten-Mausinteraktion (`CLICK`/`PRESS`/`RELEASE`/`SCROLL`/`MOVE` + `shift`/`ctrl`) | Mutierend |
| `POST` | `/api/v1/gameplay/command` | Autorisierter Einzelbefehl inkl. direktem Server-`feedback` & `command_result` | Mutierend |
| `POST` | `/api/v1/gameplay/commands/batch` | Batch-Befehlsausführung (bis 1 MB) mit direktem Pro-Befehl-Feedback | Mutierend |
| `POST` | `/api/v1/pipeline/run` | Atomare Multi-Step-Pipeline (`wait_for`, `save_as`, `assert`, `checkpoint_box`, `auto_rollback`) | Mutierend |
| `POST` | `/api/v1/world/checkpoint` | In-Memory-Region- & Spieler-Checkpoint anlegen (auch `/rollback`, `GET /checkpoints`) | Mutierend |
| `POST` | `/api/v1/testing/tick` | `ServerTickManager`-Zeitmaschine (`STATUS`, `FREEZE`, `UNFREEZE`, `STEP`, `SPRINT`, `RATE`) | Mutierend |
| `GET` | `/api/v1/diagnostics/mixins` | Live-JVM-Mixin-Inspektion (`LiveMixinInspector`: Targets, Prioritäten, Configs, Mods) | Lesend |
| `GET` | `/api/v1/diagnostics/errors` | Deduplizierter Runtime-Error-/Warning-Ringbuffer (`LiveLogSentinel`) | Lesend |
| `POST` | `/api/v1/gameplay/screenshot` | Screenshot (Vollbild oder Set-of-Mark `crop="gui"`, `annotate=true`, `grid=true`) | Lesend/Messend |
| `POST` | `/api/v1/gameplay/stop` | Not-Aus: Alle Tasten & Aktionen sofort stoppen | Sicherheitsfunktion |
| `GET` | `/api/v1/studio/shader/status` | Live-Iris-Pipeline, aktives Shaderpack, Optionen & geparste GLSL-Fehler abfragen | Lesend |
| `POST` | `/api/v1/studio/shader/reload` | Shaderpack/Optionen anwenden, Iris live neu laden & GLSL-Fehler + `compile_ms` liefern | Mutierend |
| `POST` | `/api/v1/studio/image/diff` | Look-Dev PNG-Vergleich (`mse`, `psnr_db`, `mean_abs_diff`, Luma/Clipping & Diff-Overlay PNG) | Lesend |
| `GET` | `/api/v1/studio/packs` | Verfügbare & aktivierte Resource- und Data-Packs inkl. Verzeichnisse auflisten | Lesend |
| `POST` | `/api/v1/studio/resourcepack/apply` | Resource-Packs aktivieren/deaktivieren & `client.reloadResources()` auslösen | Mutierend |
| `POST` | `/api/v1/studio/datapack/reload` | Server-Data-Packs aktivieren/deaktivieren & `server.reloadResources()` auslösen | Mutierend |

---

## 2. Detaillierte Spezifikationen

### 2.1. `GET /api/v1/gameplay/state`
Liefert den aktuellen Zustand des Spielers und seiner Umgebung.

**Response (200 OK):**
```json
{
  "in_game": true,
  "player": {
    "name": "Player123",
    "uuid": "4f5e...",
    "health": 20.0,
    "max_health": 20.0,
    "food_level": 20,
    "saturation": 5.0,
    "position": { "x": 100.5, "y": 64.0, "z": -250.3 },
    "rotation": { "yaw": 90.0, "pitch": 0.0 },
    "motion": { "x": 0.0, "y": 0.0, "z": 0.0 },
    "states": {
      "sprinting": false,
      "sneaking": false,
      "jumping": false,
      "fall_flying": false,
      "in_water": false,
      "submerged": false
    },
    "active_effects": [
      {
        "id": "minecraft:regeneration",
        "amplifier": 1,
        "duration_ticks": 600,
        "duration_seconds": 30.0
      }
    ],
    "selected_slot": 0,
    "main_hand": {
      "item_id": "minecraft:diamond_sword",
      "count": 1,
      "custom_name": "Excalibur",
      "glint": true
    },
    "off_hand": {
      "item_id": "minecraft:air",
      "count": 0
    },
    "armor": {
      "head": { "item_id": "minecraft:netherite_helmet", "count": 1 },
      "chest": { "item_id": "minecraft:elytra", "count": 1 },
      "legs": { "item_id": "minecraft:netherite_leggings", "count": 1 },
      "feet": { "item_id": "minecraft:netherite_boots", "count": 1 }
    },
    "accessories": [],
    "active_cooldowns": []
  },
  "world": {
    "name": "Benchmark_Test_World",
    "dimension": "minecraft:overworld",
    "is_paused": false,
    "current_screen": null
  }
}
```

---

### 2.2. `POST /api/v1/gameplay/look`
Richtet den Blick des Spielers auf die angegebenen Winkel aus.

**Request Body:**
```json
{
  "yaw": 180.0,
  "pitch": -15.5,
  "allow_mutations": true
}
```

**Response (200 OK):**
```json
{
  "status": "OK",
  "action": "LOOK",
  "yaw": 180.0,
  "pitch": -15.5
}
```

---

### 2.3. `POST /api/v1/gameplay/input`
Simuliert Tastatur- und Bewegungssteuerungen.

**Request Body:**
```json
{
  "forward": 1.0,
  "sideways": 0.0,
  "jump": true,
  "sneak": false,
  "sprint": true,
  "duration_ms": 500,
  "allow_mutations": true
}
```

**Response (200 OK):**
```json
{
  "status": "OK",
  "action": "INPUT",
  "duration_ms": 500
}
```

---

### 2.4. `POST /api/v1/gameplay/action`
Führt direkte Interaktionsaktionen aus (`USE` folgt dabei `MinecraftClient.doItemUse()`: erst Entity, dann Crosshair-Block, sonst Held-Item).

**Gültige Aktionen:**
- `ATTACK`: Linksklick (Angriff / Block schlagen)
- `USE`: Rechtsklick (Entity / Crosshair-Block / Held-Item, unterstützt `"sneak": true`)
- `EAT`: Sustained Use bis zum Verzehr von Nahrungsmitteln
- `SWAP_HANDS`: Tauscht Mainhand und Offhand
- `DROP`: Wirft das aktuell gehaltene Item ab
- `DOUBLE_JUMP`: Löst Doppelsprung-Aktion aus

**Request Body:**
```json
{
  "action": "USE",
  "hand": "MAIN_HAND",
  "duration_ms": 100,
  "sneak": false,
  "allow_mutations": true
}
```

---

### 2.4b `POST /api/v1/gameplay/block/interact`
Führt einen direkten Block-Rechtsklick auf exakte Zielkoordinaten und Blockseite aus (ohne manuelles Hotbar-Leeren oder `place`-Workaround).

**Request Body:**
```json
{
  "x": 10,
  "y": 64,
  "z": 10,
  "face": "up",
  "hand": "MAIN_HAND",
  "sneak": true,
  "inside_block": false,
  "allow_mutations": true
}
```

**Response (200 OK):**
```json
{
  "status": "OK",
  "success": true,
  "action": "BLOCK_INTERACT",
  "action_result": "SUCCESS"
}
```

---

### 2.5. `POST /api/v1/gameplay/inventory/equip`
Rüstet ein Item in einen Ziel-Slot aus.

**Request Body:**
```json
{
  "source_slot": 3,
  "destination": "MAIN_HAND",
  "allow_mutations": true
}
```

**Response (200 OK):**
```json
{
  "status": "OK",
  "action": "EQUIP",
  "source_slot": 3,
  "destination": "MAIN_HAND"
}
```

---

### 2.6. `POST /api/v1/gameplay/inventory/give`
Vergibt ein Item für Testzwecke an den Spieler — optional inklusive 1.21.1 Data Components via `components_snbt` (`[minecraft:custom_name=...]` oder im `{...}`-Compound-Format aus `ItemStackSummary.components_snbt`).

**Request Body:**
```json
{
  "item_id": "minecraft:paper",
  "count": 1,
  "components_snbt": "[minecraft:custom_name='\"BridgeTest\"',minecraft:custom_data={tag:\"ok\"}]",
  "allow_mutations": true
}
```

**Response (200 OK):**
```json
{
  "status": "OK",
  "success": true,
  "action": "GIVE",
  "message": "Gave 1x minecraft:paper"
}
```

---

### 2.6b `GET /api/v1/gameplay/gui`, `POST /api/v1/gameplay/gui/act` & `POST /api/v1/gameplay/gui/mouse`
`GET /api/v1/gameplay/gui` liefert Screen-Maße (`screen_width`, `screen_height`), semantischen `screen_type` (`Registries.SCREEN_HANDLER`), `HandledScreen`-Layout (`gui_left`, `gui_top`, `background_width`, `background_height`), `ScreenHandler`-Slots (inkl. `components_snbt`) sowie rekursiv gesammelte `ParentElement`-Widgets inkl. `tooltip` und `depth`. Über `?non_empty=true`, `?compact=true`, `?fields=...` und `?since_rev=N` werden leere Slots unterdrückt und unveränderte Polls mit `{"unchanged":true,"rev":N}` quittiert.

`POST /api/v1/gameplay/gui/act` löst semantische Selektoren direkt auf dem Client-Thread auf (`tooltip~=`, `text~=`, `widget:index=`, `slot:item=`, `slot:`, `xy:`) und gibt `slot_deltas` sowie `tooltip_after` zurück:

```json
{
  "selector": "slot:item=minecraft:stone",
  "button": 0,
  "action": "CLICK",
  "shift": true,
  "wait_ticks": 2,
  "allow_mutations": true
}
```

`POST /api/v1/gameplay/gui/mouse` interagiert direkt per Pixelkoordinate mit beliebigen Vanilla- und Mod-Screens:

```json
{
  "x": 145.0,
  "y": 98.0,
  "button": 1,
  "action": "CLICK",
  "scroll_delta": 0.0,
  "horizontal_delta": 0.0,
  "shift": true,
  "ctrl": false,
  "allow_mutations": true
}
```

---

### 2.6d `POST /api/v1/pipeline/run`, Checkpoints & Tick-Zeitmaschine
`POST /api/v1/pipeline/run` kombiniert Multi-Step-Befehle, Block-/GUI-Interaktionen, tick-synchronisiertes `wait_for` (`ticks`, `screen_open`, `screen_closed`, `block_id`, `block_property`, `container_contains`, `inventory_contains`, `event`), `save_as`, Inline-Assertions und automatisches `checkpoint_box`-Rollback in einem Call.

Checkpoints & Time-Machine:
- `POST /api/v1/world/checkpoint` & `POST /api/v1/world/rollback` (In-Memory Delta-Restore in wenigen Millisekunden)
- `POST /api/v1/testing/tick` (`STATUS`, `FREEZE`, `UNFREEZE`, `STEP`, `SPRINT`, `RATE`)
- `GET` `/api/v1/diagnostics/mixins` (`LiveMixinInspector`) & `GET /api/v1/diagnostics/errors` (`LiveLogSentinel`)

---

### 2.6e `Live Creative Studio` (`/api/v1/studio/*`)
- `GET /api/v1/studio/shader/status` liefert `iris_installed`, `shaders_enabled`, `current_pack`, `pipeline_class`, `using_iris_pipeline`, `profile_info`, `options`, `available_packs`, `stored_error` und `parsed_errors`.
- `POST /api/v1/studio/shader/reload` setzt optional `pack_name`, `enabled`, `options` (Iris `OptionValues`) sowie `reset_options`, triggert `Iris.reload()` auf dem Render-Thread und liefert `compile_ms`, `fallback_to_vanilla`, `parsed_errors`, `new_log_errors` und `applied_options`.
- `POST /api/v1/studio/image/diff` vergleicht zwei PNGs (`before_path`, `after_path`, `write_diff_image`, `diff_output_path`, `pixel_threshold`) und berechnet `mse`, `psnr_db`, `mean_abs_diff`, `changed_pixels_percent`, `before_mean_luma`/`after_mean_luma`, Highlight-/Shadow-Clipping sowie ein verstärktes Diff-Overlay PNG.
- `GET /api/v1/studio/packs`, `POST /api/v1/studio/resourcepack/apply` (`enable`, `disable`, `reload`) und `POST /api/v1/studio/datapack/reload` (`enable`, `disable`) laden Resource-/Data-Packs im Live-Betrieb neu und liefern `reload_ms`, `enabled_packs`, `new_errors` sowie `missing_textures`.

---

### 2.6c `POST /api/v1/gameplay/command` & `POST /api/v1/gameplay/commands/batch`
Beide Endpunkte liefern Server-Rückmeldungen direkt im HTTP-Response (`feedback`, `command_success`, `command_result` bzw. pro Eintrag in `results`), ohne Chat-Polling:

```json
{
  "commands": [
    "setblock 10 64 10 minecraft:barrel[facing=up]",
    "item replace block 10 64 10 container.0 with minecraft:diamond 5"
  ],
  "stop_on_error": true,
  "include_feedback": true,
  "allow_mutations": true
}
```

---

### 2.7. `POST /api/v1/gameplay/screenshot`
Nimmt einen Screenshot auf und speichert ihn ab.

**Request Body:**
```json
{
  "filename_prefix": "test_golden_apple_after_eat"
}
```

**Response (200 OK):**
```json
{
  "status": "OK",
  "filename": "test_golden_apple_after_eat_20261031_214500.png",
  "path": "<bridge-root>/screenshots/test_golden_apple_after_eat_20261031_214500.png",
  "width": 1920,
  "height": 1080,
  "timestamp": 1793479500000
}
```

---

### 2.8. `POST /api/v1/gameplay/stop`
Not-Aus: Deaktiviert unverzüglich alle Tastendrücke, beendet laufende Aktionen und versetzt den Controller in einen sicheren Ruhezustand. Keine Token- oder Mutations-Restriktion über die normale Authentifizierung hinaus.

**Response (200 OK):**
```json
{
  "status": "OK",
  "emergency_stop": true,
  "message": "All inputs released and gameplay actions halted."
}
```
