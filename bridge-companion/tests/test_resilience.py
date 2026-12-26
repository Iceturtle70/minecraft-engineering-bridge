"""Tests for resilience, error handling, edge cases, and stability in BridgeClient."""

from __future__ import annotations

import contextlib

import httpx
import pytest

from bridge_companion.client import (
    BridgeAuthenticationError,
    BridgeClient,
    BridgeClientError,
)
from bridge_companion.models import GraphicsUpdateRequest


def test_offline_bridge_connection_error() -> None:
    """Client properly catches connection failures to non-existent bridge."""
    client = BridgeClient(base_url="http://127.0.0.1:59999", timeout_seconds=0.5)
    with pytest.raises(BridgeClientError, match="Failed to connect to Bridge"):
        client.get_health()


def test_authentication_error_with_invalid_token(bridge_java_server) -> None:
    """Accessing protected endpoints with an invalid token raises BridgeAuthenticationError (HTTP 401)."""
    client = BridgeClient(
        base_url=bridge_java_server["url"], token="completely-wrong-token"
    )
    with pytest.raises(BridgeAuthenticationError, match="Authentication failed"):
        client.get_status()


def test_payload_too_large_rejection(bridge_java_server) -> None:
    """Sending a body > 64KB gets rejected with HTTP 413 Payload Too Large."""
    oversized_data = "x" * 70000
    with httpx.Client(timeout=3.0) as http:
        resp = http.post(
            f"{bridge_java_server['url']}/api/v1/config/graphics",
            headers={
                "X-Bridge-Token": bridge_java_server["token"],
                "Content-Type": "application/json",
            },
            content=oversized_data,
        )
        assert resp.status_code == 413
        assert "Payload Too Large" in resp.text


def test_malformed_json_graphics_update(bridge_java_server) -> None:
    """Sending non-JSON or malformed payload returns HTTP 400."""
    with httpx.Client(timeout=3.0) as http:
        # 1. Non-JSON body
        resp1 = http.post(
            f"{bridge_java_server['url']}/api/v1/config/graphics",
            headers={
                "X-Bridge-Token": bridge_java_server["token"],
                "Content-Type": "application/json",
            },
            content="not-a-json-object",
        )
        assert resp1.status_code == 400
        assert "Malformed JSON" in resp1.text

        # 2. Broken JSON keys
        resp2 = http.post(
            f"{bridge_java_server['url']}/api/v1/config/graphics",
            headers={
                "X-Bridge-Token": bridge_java_server["token"],
                "Content-Type": "application/json",
            },
            content="{broken: json content",
        )
        assert resp2.status_code == 400
        assert "error" in resp2.text


def test_duplicate_command_idempotency(bridge_java_server) -> None:
    """Submitting the same command_id multiple times is idempotent and returns identical responses."""
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )
    cmd_id = "test-idem-companion-42"

    req = GraphicsUpdateRequest(command_id=cmd_id, render_distance=16)
    resp1 = client.update_graphics(req)
    assert resp1.command_id == cmd_id
    assert resp1.success is True

    # Re-send same command_id
    resp2 = client.update_graphics(req)
    assert resp2.command_id == cmd_id
    assert resp2.success is True
    assert resp1.model_dump() == resp2.model_dump()


def test_concurrent_jfr_conflict_handling(bridge_java_server) -> None:
    """Starting a second JFR recording while one is already running raises 409 Conflict."""
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    # Ensure any lingering JFR is stopped
    with contextlib.suppress(BridgeClientError):
        client.stop_jfr()

    start_res1 = client.start_jfr(name="jfr-conflict-test")
    assert start_res1["success"] is True

    try:
        # Starting another JFR recording must fail with 409 Conflict
        with pytest.raises(BridgeClientError, match="409"):
            client.start_jfr(name="jfr-conflict-test-2")
    finally:
        # Clean up
        client.stop_jfr()


def test_rollback_empty_snapshot_handling(bridge_java_server) -> None:
    """Rolling back repeatedly until snapshots are exhausted returns HTTP 400 error cleanly."""
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    # Roll back all existing snapshots
    for _ in range(10):
        try:
            client.rollback_graphics()
        except BridgeClientError:
            break

    # Now with empty stack, another rollback should fail with 400 Bad Request
    with pytest.raises(BridgeClientError, match="400"):
        client.rollback_graphics()
