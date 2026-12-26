"""Minecraft Engineering Bridge 5.1 Companion Package.

Precision engineering diagnostics, Live Creative Studio, telemetry, and automated testing
platform for Minecraft Fabric 1.21.1 and AI development agents.
"""

from __future__ import annotations

__version__ = "5.1.0"

from bridge_companion.bridge_doctor import BridgeDoctor
from bridge_companion.client import BridgeClient, BridgeClientError
from bridge_companion.mod_conflict_analyzer import ModConflictAnalyzer
from bridge_companion.record_replay import RecordReplayEngine
from bridge_companion.regression_finder import PerformanceRegressionFinder
from bridge_companion.root_cause_analyzer import RootCauseAnalyzer
from bridge_companion.smart_test_generator import SmartTestGenerator
from bridge_companion.technical_memory import TechnicalMemoryEngine
from bridge_companion.test_harness import DeterministicTestHarness

__all__ = [
    "BridgeClient",
    "BridgeClientError",
    "BridgeDoctor",
    "DeterministicTestHarness",
    "ModConflictAnalyzer",
    "PerformanceRegressionFinder",
    "RecordReplayEngine",
    "RootCauseAnalyzer",
    "SmartTestGenerator",
    "TechnicalMemoryEngine",
    "__version__",
]


def main() -> None:
    print(f"Minecraft Engineering Bridge Companion {__version__}")
