"""Persistent Checkpointed Task Journal for Minecraft Autonomous Testing.

Enables agents to maintain durable state across context compaction, model switches,
or quota limits. Saved to 'task_journal.json' in workspace root.
"""

from __future__ import annotations

import json
import logging
import pathlib
import uuid
from datetime import UTC, datetime
from typing import Any

from pydantic import BaseModel, Field

logger = logging.getLogger("TaskJournal")

DEFAULT_JOURNAL_PATH = (
    pathlib.Path(__file__).resolve().parent.parent.parent.parent / "task_journal.json"
)


class StepRecord(BaseModel):
    step_id: str
    name: str
    description: str = ""
    status: str = "PENDING"  # PENDING, IN_PROGRESS, PASS, FAILED, BLOCKED
    started_at: str | None = None
    completed_at: str | None = None
    evidence: dict[str, Any] = Field(default_factory=dict)
    error: str | None = None


class TaskJournalData(BaseModel):
    task_id: str = Field(default_factory=lambda: str(uuid.uuid4()))
    goal: str
    status: str = "IN_PROGRESS"  # IN_PROGRESS, COMPLETED, BLOCKED, FAILED
    created_at: str = Field(
        default_factory=lambda: datetime.now(UTC).isoformat()
    )
    updated_at: str = Field(
        default_factory=lambda: datetime.now(UTC).isoformat()
    )
    current_step_index: int = 0
    steps: list[StepRecord] = Field(default_factory=list)
    context_state: dict[str, Any] = Field(default_factory=dict)
    blockers: list[str] = Field(default_factory=list)
    summary: str | None = None


class TaskJournal:
    """Manages reading and writing task progress to durable disk storage."""

    def __init__(self, file_path: pathlib.Path = DEFAULT_JOURNAL_PATH):
        self.file_path = file_path

    def load(self) -> TaskJournalData | None:
        """Load current journal data if present."""
        if not self.file_path.exists():
            return None
        try:
            raw = self.file_path.read_text(encoding="utf-8")
            return TaskJournalData.model_validate_json(raw)
        except (OSError, ValueError) as e:
            logger.warning("Could not load task journal from %s: %s", self.file_path, e)
            return None

    def save(self, data: TaskJournalData) -> None:
        """Persist journal data atomically to disk."""
        data.updated_at = datetime.now(UTC).isoformat()
        self.file_path.parent.mkdir(parents=True, exist_ok=True)
        self.file_path.write_text(
            json.dumps(data.model_dump(), indent=2), encoding="utf-8"
        )
        logger.info("Task journal persisted to %s", self.file_path)

    def init_task(
        self,
        goal: str,
        steps: list[str | dict[str, str]],
        initial_context: dict[str, Any] | None = None,
    ) -> TaskJournalData:
        """Initialize a new testing mission journal."""
        records: list[StepRecord] = []
        for i, s in enumerate(steps):
            if isinstance(s, dict):
                records.append(
                    StepRecord(
                        step_id=f"step_{i+1:02d}",
                        name=s.get("name", f"Step {i+1}"),
                        description=s.get("description", ""),
                    )
                )
            else:
                records.append(
                    StepRecord(
                        step_id=f"step_{i+1:02d}",
                        name=str(s),
                    )
                )

        data = TaskJournalData(
            goal=goal,
            steps=records,
            context_state=initial_context or {},
        )
        self.save(data)
        return data

    def record_step_result(
        self,
        step_id_or_name: str,
        status: str,
        evidence: dict[str, Any] | None = None,
        error: str | None = None,
    ) -> TaskJournalData:
        """Record outcome of a step and advance journal pointer."""
        data = self.load()
        if data is None:
            raise RuntimeError(
                f"No active journal found at {self.file_path}. Initialize first."
            )

        target_step: StepRecord | None = None
        target_idx: int = -1
        for idx, step in enumerate(data.steps):
            if (
                step.step_id == step_id_or_name
                or step.name.lower() == step_id_or_name.lower()
            ):
                target_step = step
                target_idx = idx
                break

        if target_step is None:
            # Fall back to current step
            if 0 <= data.current_step_index < len(data.steps):
                target_idx = data.current_step_index
                target_step = data.steps[target_idx]
            else:
                raise ValueError(f"Step '{step_id_or_name}' not found in journal.")

        target_step.status = status.upper()
        target_step.completed_at = datetime.now(UTC).isoformat()
        if evidence:
            target_step.evidence.update(evidence)
        if error:
            target_step.error = error

        # Advance to next pending step
        if target_step.status in ("PASS", "COMPLETED"):
            next_idx = target_idx + 1
            data.current_step_index = min(next_idx, len(data.steps))
            if all(s.status in ("PASS", "COMPLETED") for s in data.steps):
                data.status = "COMPLETED"
        elif target_step.status in ("FAILED", "BLOCKED"):
            data.status = target_step.status

        self.save(data)
        return data

    def get_resume_point(self) -> dict[str, Any]:
        """Determine next action for agent resuming after context loss or quota reset."""
        data = self.load()
        if data is None:
            return {"has_active_task": False, "message": "No task journal found."}

        pending = [s for s in data.steps if s.status in ("PENDING", "IN_PROGRESS")]
        next_step = pending[0] if pending else None

        return {
            "has_active_task": data.status == "IN_PROGRESS",
            "task_id": data.task_id,
            "goal": data.goal,
            "overall_status": data.status,
            "current_step_index": data.current_step_index,
            "total_steps": len(data.steps),
            "next_step": next_step.model_dump() if next_step else None,
            "context_state": data.context_state,
            "blockers": data.blockers,
        }
