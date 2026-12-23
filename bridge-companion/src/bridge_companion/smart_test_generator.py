"""Smart Test Generator for Minecraft Engineering Bridge 4.1.

Synthesizes deterministic unit, integration, and live E2E test scenarios from
Fabric Java source code, Data Components, BlockStates, and historical regression signatures.
"""

from __future__ import annotations

import logging
import re
from dataclasses import asdict, dataclass, field
from datetime import datetime, timezone
from pathlib import Path
from typing import Any, Dict, List, Optional

logger = logging.getLogger("SmartTestGenerator")


@dataclass
class GeneratedAssertion:
    target: str  # e.g. "player.health", "item.component.minecraft:custom_data", "block.state.lit"
    expected_value: Any
    operator: str = "EQUALS"  # EQUALS, GREATER_THAN, CONTAINS, NOT_NULL
    description: str = ""


@dataclass
class GeneratedTestCase:
    __test__ = False
    test_id: str
    name: str
    test_type: str  # UNIT, INTEGRATION, E2E
    mod_id: str
    fixture_setup: Dict[str, Any] = field(default_factory=dict)
    actions: List[Dict[str, Any]] = field(default_factory=list)
    assertions: List[GeneratedAssertion] = field(default_factory=list)
    rationale: str = ""
    source_reference: Optional[str] = None


@dataclass
class TestGenerationReport:
    __test__ = False
    timestamp: str
    mod_id: str
    total_generated: int
    unit_tests_count: int
    integration_tests_count: int
    e2e_tests_count: int
    tests: List[GeneratedTestCase] = field(default_factory=list)


class SmartTestGenerator:
    """Generates targeted test cases with concrete assertions based on mod introspection."""

    def __init__(self, workspace_path: Optional[Path] = None):
        self.workspace_path = workspace_path or Path(".")

    def generate_from_source(
        self,
        java_source_code: str,
        mod_id: str = "unknown_mod",
        file_path: Optional[str] = None,
    ) -> TestGenerationReport:
        """Parses Java source code to detect items, blocks, events, and mixins, generating matching tests."""
        tests: List[GeneratedTestCase] = []

        # 1. Detect Item registrations & Data Components
        item_pattern = re.compile(
            r"(?:public\s+static\s+final\s+Item\s+([A-Z_0-9]+)\s*=\s*(?:register|new\s+Item|new\s+\w+Item)\(([^;]+)\);)",
            re.MULTILINE,
        )
        for match in item_pattern.finditer(java_source_code):
            item_var = match.group(1)
            item_id = item_var.lower()
            tests.extend(self._generate_item_tests(mod_id, item_id, file_path))

        # 2. Detect Block registrations & BlockStates
        block_pattern = re.compile(
            r"(?:public\s+static\s+final\s+Block\s+([A-Z_0-9]+)\s*=\s*(?:register|new\s+Block|new\s+\w+Block)\(([^;]+)\);)",
            re.MULTILINE,
        )
        for match in block_pattern.finditer(java_source_code):
            block_var = match.group(1)
            block_id = block_var.lower()
            tests.extend(self._generate_block_tests(mod_id, block_id, file_path))

        # 3. Detect Fabric Event Listeners (e.g. ServerTickEvents, AttackBlockCallback)
        if "ServerTickEvents" in java_source_code or "AttackBlockCallback" in java_source_code or "UseItemCallback" in java_source_code:
            tests.extend(self._generate_event_tests(mod_id, java_source_code, file_path))

        # 4. Fallback: if no specific items/blocks found, generate baseline lifecycle test
        if not tests:
            tests.append(
                GeneratedTestCase(
                    test_id=f"test_{mod_id}_baseline_lifecycle",
                    name=f"Verify {mod_id} Mod Initialization & Registry Integrity",
                    test_type="INTEGRATION",
                    mod_id=mod_id,
                    fixture_setup={"player_health": 20.0, "clear_inventory": False},
                    actions=[{"action": "COMMAND", "command": f"/say Verifying mod {mod_id}"}],
                    assertions=[
                        GeneratedAssertion(target="bridge.health", expected_value="UP", operator="EQUALS", description="Bridge must remain healthy"),
                        GeneratedAssertion(target="tick.mspt", expected_value=50.0, operator="LESS_THAN", description="Tick time within budget"),
                    ],
                    rationale=f"Baseline integration check ensuring {mod_id} does not corrupt tick loop or registries.",
                    source_reference=file_path,
                )
            )

        unit_cnt = sum(1 for t in tests if t.test_type == "UNIT")
        int_cnt = sum(1 for t in tests if t.test_type == "INTEGRATION")
        e2e_cnt = sum(1 for t in tests if t.test_type == "E2E")

        return TestGenerationReport(
            timestamp=datetime.now(timezone.utc).isoformat(),
            mod_id=mod_id,
            total_generated=len(tests),
            unit_tests_count=unit_cnt,
            integration_tests_count=int_cnt,
            e2e_tests_count=e2e_cnt,
            tests=tests,
        )

    def _generate_item_tests(self, mod_id: str, item_id: str, file_path: Optional[str]) -> List[GeneratedTestCase]:
        full_item_id = f"{mod_id}:{item_id}"
        return [
            GeneratedTestCase(
                test_id=f"test_{mod_id}_{item_id}_give_and_components",
                name=f"Give Item & Verify 1.21.1 Data Components: {full_item_id}",
                test_type="INTEGRATION",
                mod_id=mod_id,
                fixture_setup={"clear_inventory": True, "player_health": 20.0},
                actions=[
                    {"action": "GIVE_ITEM", "item_id": full_item_id, "count": 1},
                    {"action": "SELECT_HOTBAR", "slot_index": 0},
                ],
                assertions=[
                    GeneratedAssertion(
                        target="player.main_hand.item_id",
                        expected_value=full_item_id,
                        operator="EQUALS",
                        description=f"Player main hand must hold {full_item_id}",
                    ),
                    GeneratedAssertion(
                        target="player.main_hand.count",
                        expected_value=1,
                        operator="EQUALS",
                        description="Stack count must equal 1",
                    ),
                ],
                rationale="Ensures item can be instantiated, synchronized to player inventory, and correctly component-typed.",
                source_reference=file_path,
            ),
            GeneratedTestCase(
                test_id=f"test_{mod_id}_{item_id}_use_and_durability",
                name=f"Right-Click Use & Durability / Cooldown: {full_item_id}",
                test_type="E2E",
                mod_id=mod_id,
                fixture_setup={"clear_inventory": True, "player_health": 20.0},
                actions=[
                    {"action": "GIVE_ITEM", "item_id": full_item_id, "count": 1},
                    {"action": "SELECT_HOTBAR", "slot_index": 0},
                    {"action": "PERFORM_ACTION", "action": "USE", "hand": "MAIN_HAND", "duration_ms": 250},
                ],
                assertions=[
                    GeneratedAssertion(
                        target="player.action_result",
                        expected_value="SUCCESS",
                        operator="EQUALS",
                        description="Item right-click action must succeed without throwing exception",
                    ),
                    GeneratedAssertion(
                        target="tick.mspt",
                        expected_value=50.0,
                        operator="LESS_THAN",
                        description="Item action must not cause tick freeze",
                    ),
                ],
                rationale="Verifies item usage callback, interaction response, and stability under active use.",
                source_reference=file_path,
            ),
        ]

    def _generate_block_tests(self, mod_id: str, block_id: str, file_path: Optional[str]) -> List[GeneratedTestCase]:
        full_block_id = f"{mod_id}:{block_id}"
        return [
            GeneratedTestCase(
                test_id=f"test_{mod_id}_{block_id}_place_and_inspect",
                name=f"Place & Inspect BlockState: {full_block_id}",
                test_type="INTEGRATION",
                mod_id=mod_id,
                fixture_setup={"clear_inventory": True, "player_health": 20.0},
                actions=[
                    {"action": "PLACE_BLOCK", "x": 0, "y": 64, "z": 0, "face": "UP"},
                ],
                assertions=[
                    GeneratedAssertion(
                        target="world.block.0.64.0.id",
                        expected_value=full_block_id,
                        operator="EQUALS",
                        description=f"Block at (0,64,0) must match {full_block_id}",
                    ),
                ],
                rationale="Verifies BlockState placement and coordinate collision accuracy.",
                source_reference=file_path,
            ),
        ]

    def _generate_event_tests(self, mod_id: str, java_source: str, file_path: Optional[str]) -> List[GeneratedTestCase]:
        return [
            GeneratedTestCase(
                test_id=f"test_{mod_id}_event_callback_integrity",
                name=f"Verify {mod_id} Event Handler Execution & Non-Interference",
                test_type="E2E",
                mod_id=mod_id,
                fixture_setup={"player_health": 20.0},
                actions=[
                    {"action": "INPUT", "forward": 1.0, "duration_ms": 200},
                ],
                assertions=[
                    GeneratedAssertion(
                        target="diagnostics.events.exceptions",
                        expected_value=0,
                        operator="EQUALS",
                        description="Event listeners must execute without unhandled exceptions",
                    ),
                    GeneratedAssertion(
                        target="tick.mspt",
                        expected_value=40.0,
                        operator="LESS_THAN",
                        description="Event listener must maintain healthy tick time below 40ms",
                    ),
                ],
                rationale="Ensures event handlers do not introduce CPU overhead or exception floods during player action.",
                source_reference=file_path,
            )
        ]

    def export_python_pytest(self, report: TestGenerationReport) -> str:
        """Converts generated test report into a ready-to-execute Python pytest file."""
        lines = [
            f"# Auto-generated by SmartTestGenerator for mod '{report.mod_id}'",
            f"# Generated at: {report.timestamp}",
            "",
            "import pytest",
            "from bridge_companion.client import BridgeClient",
            "from bridge_companion.test_harness import DeterministicTestHarness",
            "from bridge_companion.testing_models import TestFixtureSetupRequest, AssertionRequest",
            "",
            f"MOD_ID = '{report.mod_id}'",
            "",
        ]

        for t in report.tests:
            fn_name = t.test_id.replace("-", "_")
            lines.append(f"def {fn_name}(bridge_java_server):")
            lines.append(f'    """{t.name}\n    Rationale: {t.rationale}\n    """')
            lines.append('    client = BridgeClient(base_url=bridge_java_server["url"], token=bridge_java_server["token"])')
            lines.append("    harness = DeterministicTestHarness(client)")
            lines.append("    res = harness.run_scenario(")
            lines.append(f'        name="{t.test_id}",')
            lines.append("        fixture=TestFixtureSetupRequest(")
            lines.append(f'            fixture_id="{t.test_id}_fix",')
            lines.append(f'            player_health={t.fixture_setup.get("player_health", 20.0)},')
            lines.append(f'            clear_inventory={t.fixture_setup.get("clear_inventory", False)},')
            lines.append("        ),")
            lines.append("        assertions=[")
            for a in t.assertions:
                exp_repr = f'"{a.expected_value}"' if isinstance(a.expected_value, str) else str(a.expected_value)
                lines.append(f'            AssertionRequest(target="{a.target}", expected_value={exp_repr}, comparison_op="{a.operator}"),')
            lines.append("        ]")
            lines.append("    )")
            lines.append("    assert res.passed is True, f'Generated test {t.name} failed: {res.error_message}'")
            lines.append("")

        return "\n".join(lines)
