# Minecraft Engineering Bridge – Fabric Mod (5.1.0)

Die **Bridge Mod** ist die spieleigene Fabric-Komponente der Minecraft Engineering Bridge. Sie läuft innerhalb des Minecraft-Clients (Java 21 / Fabric 1.21.1) und stellt einen sicheren, loopback-gebundenen HTTP-Server mit **Live Creative Studio** (`StudioHandler`, `ImageDiffAnalyzer`, `GlslErrorParser`, `LiveShaderDriver` für Iris 1.8.14, `LivePackDriver` für Resource-/Data-Packs), `PipelineEngine` + `wait_for`, semantischer GUI-Steuerung (`gui/act` + `screen_type`), `StateRevisionTracker`-Delta-Wire-Mode, Set-of-Mark-Screenshots (`ScreenshotImageProcessor`), In-Memory World-Checkpoints, `ServerTickManager`-Zeitmaschine, Live-Frametime-/Packet-Mixins, `LiveLogSentinel`, `LiveMixinInspector`, `Fabric Transfer API`-Inspektion und 1.21.1-Data-Components-SNBT bereit.

---

## Build

```powershell
$env:JAVA_HOME = "<path-to-jdk21>"
cd .\bridge-mod
.\gradlew.bat compileJava test build
```

Das erzeugte Mod-JAR liegt anschließend unter:
`build/libs/minecraft-bridge-mod-5.1.0.jar`

## Unit- und Stresstests

```powershell
.\gradlew.bat test
```

Führt alle 75 JUnit-5-Tests aus (`Bridge50Test` (6), `Bridge51StudioTest` (4), `BridgeServerTest` (11), `DiagnosticsAndInspectionTest` (9), `GameplayTest` (22), `WorldPerceptionTest` (17), `StabilityAndStressTest` (6)).

---

## Architekturhinweise
- **Reiner JDK-HTTP-Kern:** `BridgeHttpServer`, `StudioHandler`, `StudioPayloads`, `GlslErrorParser`, `ImageDiffAnalyzer`, `GameplayHandler`, `PerceptionHandler`, `PipelineHandler`, `PipelineEngine`, `ScreenshotImageProcessor`, `StateRevisionTracker`, `SimpleJsonParser`, `SecurityFilter` und `MockMinecraftAdapter` enthalten keinerlei Minecraft-, Fabric-, Mixin-, Log4j2- oder Gson-Imports, sodass Python-Integrationstests den Server direkt headless gegen `build/classes/java/main` starten können.
- **Modulare Live-Treiber (`adapter/live/`):** `LiveMinecraftAdapter` delegiert Thread-Marshaling, Batch-Commands, semantische GUI-Steuerung, Set-of-Mark-Screenshots, Checkpoints/Time-Machine, Iris-Shader-Hot-Reload und Resource-/Data-Pack-Reloads sauber an `LiveThreadExecutor`, `LiveCommandDriver`, `LiveGuiDriver`, `LiveScreenshotDriver`, `LiveWorldCheckpointDriver`, `LiveShaderDriver` und `LivePackDriver`.
- **Mixins (4 aktiv in `minecraft_bridge.mixins.json`):** `HandledScreenAccessor`, `InputUtilModifierMixin`, `FrametimeRenderMixin` (echte Render-Frametimes) und `ClientConnectionPacketMixin` (echte C2S/S2C-Pakettelemetrie).

---

## Konfiguration (`config/engineering-bridge.json`)

Die Konfigurationsdatei wird beim ersten Spielstart automatisch erzeugt:

```json
{
  "port": 28888,
  "authToken": "dein-geheimes-token-hier",
  "logBufferSize": 1000,
  "frametimeBufferSize": 10000,
  "allowGraphicsControl": true,
  "autoStart": true
}
```

- `port`: Port des embedded HTTP-Servers (Standard: `28888`).
- `authToken`: Geheimes Authentifizierungstoken für den Header `X-Bridge-Token`.
- `logBufferSize`: Maximale Anzahl im Ringbuffer gespeicherter Logzeilen (Standard: `1000`).
- `frametimeBufferSize`: Maximale Anzahl gespeicherter Frametimes in Nanosekunden (Standard: `10000`).
- `allowGraphicsControl`: Erlaubt kontrollierte Änderungen von Grafikeinstellungen via REST-API.
- `autoStart`: Startet den HTTP-Server beim Laden des Client-Modloaders.
