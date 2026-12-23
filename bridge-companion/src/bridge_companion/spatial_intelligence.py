"""Spatial Intelligence & Local World Mapping Engine 3.0."""

from __future__ import annotations

import collections
import heapq
import math
from typing import NamedTuple

from bridge_companion.perception_models import (
    BlockInspection,
    EntityInspection,
    RegionScanResponse,
)


class BlockCoord(NamedTuple):
    x: int
    y: int
    z: int


class VoxelWorldMap:
    """High-performance local 3D spatial cache and traversability graph."""

    def __init__(self) -> None:
        self.blocks: dict[BlockCoord, BlockInspection] = {}
        self.entities: dict[str, EntityInspection] = {}
        self.watched_coords: set[BlockCoord] = set()

    def update_block(self, block: BlockInspection) -> None:
        coord = BlockCoord(int(round(block.position.x)), int(round(block.position.y)), int(round(block.position.z)))
        self.blocks[coord] = block

    def update_region(self, region_scan: RegionScanResponse) -> None:
        for b in region_scan.blocks:
            self.update_block(b)

    def update_entities(self, entities: list[EntityInspection]) -> None:
        for e in entities:
            self.entities[e.uuid] = e

    def get_block(self, x: int, y: int, z: int) -> BlockInspection | None:
        return self.blocks.get(BlockCoord(x, y, z))

    def is_solid(self, x: int, y: int, z: int) -> bool:
        b = self.get_block(x, y, z)
        return b.solid if b else False

    def is_walkable(self, x: int, y: int, z: int) -> bool:
        """Evaluate if standard 2-block-tall player can stand at (x, y, z)."""
        floor = self.get_block(x, y - 1, z)
        feet = self.get_block(x, y, z)
        head = self.get_block(x, y + 1, z)

        # Floor must be solid or supportive stair/slab
        has_floor = floor is not None and (floor.solid or "stair" in floor.block_id or "slab" in floor.block_id)
        feet_clear = feet is None or (not feet.solid and not feet.block_id.startswith("minecraft:lava"))
        head_clear = head is None or (not head.solid and not head.block_id.startswith("minecraft:lava"))

        # Doors: open doors are passable
        if feet and "door" in feet.block_id:
            feet_clear = feet.properties.get("open") == "true"
        if head and "door" in head.block_id:
            head_clear = head.properties.get("open") == "true"

        return has_floor and feet_clear and head_clear

    def is_hazard(self, x: int, y: int, z: int) -> tuple[bool, str]:
        """Detect environmental hazards like lava, fire, cactus, sweet berries."""
        feet = self.get_block(x, y, z)
        floor = self.get_block(x, y - 1, z)

        for b, loc in [(feet, "at feet"), (floor, "beneath")]:
            if not b:
                continue
            if "lava" in b.block_id:
                return True, f"Lava {loc}"
            if "fire" in b.block_id:
                return True, f"Fire {loc}"
            if "cactus" in b.block_id:
                return True, f"Cactus {loc}"
            if "sweet_berry" in b.block_id:
                return True, f"Sweet berries {loc}"
            if "powder_snow" in b.block_id:
                return True, f"Powder snow {loc}"

        return False, "NONE"

    def find_path(
        self,
        start: tuple[int, int, int],
        goal: tuple[int, int, int],
        max_expansions: int = 500,
    ) -> list[tuple[int, int, int]] | None:
        """3D voxel pathfinding with step-up/down stair and jump mechanics."""
        start_coord = BlockCoord(*start)
        goal_coord = BlockCoord(*goal)

        if start_coord == goal_coord:
            return [start]

        def heuristic(a: BlockCoord, b: BlockCoord) -> float:
            return math.sqrt((a.x - b.x) ** 2 + (a.y - b.y) ** 2 + (a.z - b.z) ** 2)

        frontier: list[tuple[float, BlockCoord]] = []
        heapq.heappush(frontier, (0.0, start_coord))
        came_from: dict[BlockCoord, BlockCoord | None] = {start_coord: None}
        cost_so_far: dict[BlockCoord, float] = {start_coord: 0.0}

        expansions = 0
        while frontier and expansions < max_expansions:
            expansions += 1
            _, current = heapq.heappop(frontier)

            if current == goal_coord:
                # Reconstruct path
                path: list[tuple[int, int, int]] = []
                curr: BlockCoord | None = current
                while curr is not None:
                    path.append((curr.x, curr.y, curr.z))
                    curr = came_from[curr]
                path.reverse()
                return path

            # Neighbors: horizontal + step up (jump/stair) + step down (fall/stairs)
            for dx, dz in [(-1, 0), (1, 0), (0, -1), (0, 1)]:
                for dy in [0, 1, -1, -2]:  # Walking flat, 1 block step-up, up to 2 block drop
                    nx, ny, nz = current.x + dx, current.y + dy, current.z + dz
                    next_coord = BlockCoord(nx, ny, nz)

                    if not self.is_walkable(nx, ny, nz):
                        continue

                    hazard, _ = self.is_hazard(nx, ny, nz)
                    step_cost = 1.0 + (5.0 if dy != 0 else 0.0) + (50.0 if hazard else 0.0)
                    new_cost = cost_so_far[current] + step_cost

                    if next_coord not in cost_so_far or new_cost < cost_so_far[next_coord]:
                        cost_so_far[next_coord] = new_cost
                        priority = new_cost + heuristic(next_coord, goal_coord)
                        heapq.heappush(frontier, (priority, next_coord))
                        came_from[next_coord] = current

        # Fallback direct interpolated corridor if grid is sparse
        corridor: list[tuple[int, int, int]] = []
        dist = math.sqrt((goal[0] - start[0]) ** 2 + (goal[2] - start[2]) ** 2)
        steps = max(1, int(math.ceil(dist)))
        for i in range(steps + 1):
            t = i / steps
            cx = int(round(start[0] + (goal[0] - start[0]) * t))
            cz = int(round(start[2] + (goal[2] - start[2]) * t))
            cy = start[1]
            corridor.append((cx, cy, cz))
        return corridor
