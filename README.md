# Minecraft Engineering Bridge

Reproduce a Minecraft mod bug, inspect the game state and turn the observed behavior into a regression test. The bridge pairs a client-side Fabric mod for Minecraft Java Edition 1.21.1 with a Python client, a command-line interface and a Model Context Protocol (MCP) server.

For example, a test can watch a grass block, mine it in an isolated world and check that its state changed to air. The [block watch test](bridge-companion/tests/test_world_perception.py) runs that sequence against a Java mock server. It gives you a repeatable starting point before you try the same change in a game client.

## Try it without launching Minecraft

Install JDK 21, Python 3.11 and [uv](https://docs.astral.sh/uv/). Set `JAVA_HOME` and put the same JDK's `bin` directory first on your path. Run these commands from the repository root in PowerShell.

```powershell
cd bridge-mod
.\gradlew.bat build
cd ..\bridge-companion
uv sync --locked
uv run --locked python -m pytest -q
uv run --locked bridge-cli diagnostics --help
```

On macOS or Linux, use `./gradlew build` for the Gradle step. The first build downloads dependencies. The Python integration suite starts its own mock server on loopback port 28898 and uses the Java classes from the Gradle build. No game installation, account, personal save or external AI service is needed for these tests.

## Inspect a mod in a test instance

1. Set up a separate Minecraft 1.21.1 client with Fabric Loader and Fabric API. The [build properties](bridge-mod/gradle.properties) list the versions used here.
2. Copy `bridge-mod/build/libs/minecraft-bridge-mod-4.1.0.jar` into that instance's `mods` directory. Use a disposable save named `Engineering_Autonomous_Test_World`. Keep your regular saves out of the instance.
3. Launch the test instance. From `bridge-companion`, run `uv run --locked bridge-cli health`. The client checks the local server at `127.0.0.1:28888`. A successful response includes `"status": "UP"`.
4. For authenticated requests, use the test instance's temporary `config/.bridge_token`. The companion can discover it in a Prism Launcher instance named `1.21.1-engineering-test` under `PRISMLAUNCHER_DATA_DIR`. A trusted local process can also provide it through `BRIDGE_TOKEN`. Keep it out of shell history, screenshots, issue reports and version control.
5. Try `uv run --locked bridge-cli diagnostics ticks` to inspect tick timings. See [the companion guide](bridge-companion/README.md) for a Python example.

## What to explore

| Task | Starting point |
| --- | --- |
| Inspect item components, inventories, blocks and entities | [Python client](bridge-companion/src/bridge_companion/client.py) |
| Track state changes across a test scenario | [Record and replay](bridge-companion/src/bridge_companion/record_replay.py) |
| Investigate a crash or a mixin conflict | [Diagnostic tests with sample traces](bridge-companion/tests/test_root_cause_and_conflicts.py) |
| Compare performance between runs | [Regression detection tests](bridge-companion/tests/test_regression_finder.py) |
| Connect a trusted MCP client over stdio | [MCP tools](bridge-companion/src/bridge_companion/mcp_server.py) and [capability manifest](bridge-agent-manifest.json) |

## Limits and safety

This is the first public source snapshot of version 4.1.0. The examples use synthetic data. Mock tests check API behavior and fixture logic. Live rendering, third-party mod interactions and launcher behavior need separate testing on your own setup.

The bridge can read chat and local diagnostics, change game state, write files and control a test launcher. Keep the service on loopback. Review MCP actions before approving them. Never use a production world, a shared server or an instance that holds valuable saves. A world name alone cannot isolate your data.

## Contributing

For a bug report, include the loader and mod versions, the smallest steps that reproduce it, the expected result and the observed result. Remove personal data and session values. A failing mock test is particularly helpful.

The bridge code is available under the [MIT License](LICENSE). The Gradle wrapper retains its [own license](bridge-mod/gradle/wrapper/LICENSE) and [notices](bridge-mod/gradle/wrapper/NOTICE). This independent project is unaffiliated with Mojang or Microsoft.
