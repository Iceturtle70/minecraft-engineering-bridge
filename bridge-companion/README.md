# Bridge Companion

Use the Python client, CLI or MCP server to inspect an isolated Minecraft Engineering Bridge instance. Start with the [repository setup and mock test instructions](../README.md).

From this directory, install the locked environment with `uv sync --locked`. The client defaults to `http://127.0.0.1:28888`. With the mod running in a disposable instance, try `uv run --locked bridge-cli health` for a read-only connectivity check.

```python
from bridge_companion import BridgeClient

health = BridgeClient().get_health()
print(health.status, health.minecraft_version)
```

The `bridge-mcp` command communicates over standard input and output. Only connect trusted clients. Review tool calls that change game state, write local files or manage the launcher. Keep recordings, chat content and session credentials on your machine.
