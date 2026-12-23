"""Tests for Controlled Graphics Configuration, Pre-Flight Snapshots, and Rollback."""

import pytest

from bridge_companion.client import BridgeClient
from bridge_companion.models import GraphicsUpdateRequest


def test_graphics_update_and_verification(bridge_java_server):
    client = BridgeClient(
        base_url=bridge_java_server["url"], token=bridge_java_server["token"]
    )

    # 1. Update settings
    req = GraphicsUpdateRequest(
        render_distance=16,
        max_fps=120,
        vsync=True,
    )
    cmd_resp = client.update_graphics(req)

    assert cmd_resp.success is True
    assert cmd_resp.snapshot_id is not None
    assert "render_distance" in cmd_resp.applied_changes
    assert cmd_resp.applied_changes["render_distance"]["new"] == 16
    assert cmd_resp.applied_changes["max_fps"]["new"] == 120

    # 2. Check live status reflects updated settings
    status = client.get_status()
    assert status.graphics.render_distance == 16
    assert status.graphics.max_fps == 120
    assert status.graphics.vsync is True

    # 3. Verify snapshots list contains the snapshot
    snaps = client.get_snapshots()
    assert snaps["total"] > 0
    snapshot_ids = [s["snapshot_id"] for s in snaps["snapshots"]]
    assert cmd_resp.snapshot_id in snapshot_ids

    # 4. Trigger rollback
    rb_resp = client.rollback_graphics()
    assert rb_resp["success"] is True
    assert rb_resp["restored"] is True

    # 5. Check live status reflects rolled back state
    status_after_rb = client.get_status()
    assert status_after_rb.graphics.render_distance == 12


from pydantic import ValidationError


def test_graphics_boundary_validation():
    # Client-side validation prevents out-of-boundary requests
    with pytest.raises(ValidationError):
        GraphicsUpdateRequest(render_distance=99)

    with pytest.raises(ValidationError):
        GraphicsUpdateRequest(simulation_distance=1)
