"""Exercise the CLI against the isolated Java adapter."""

import json
import sys

import pytest

from bridge_companion.cli import main


@pytest.mark.parametrize(
    "command", [("health",), ("diagnostics", "gc"), ("diagnostics", "events")]
)
def test_read_only_commands(bridge_java_server, monkeypatch, capsys, command) -> None:
    monkeypatch.setenv("BRIDGE_TOKEN", bridge_java_server["token"])
    monkeypatch.setattr(
        sys, "argv", ["bridge-cli", "--url", bridge_java_server["url"], *command]
    )
    main()
    response = json.loads(capsys.readouterr().out)
    assert isinstance(response, dict) and response
    if command == ("health",):
        assert response["status"] == "UP"
