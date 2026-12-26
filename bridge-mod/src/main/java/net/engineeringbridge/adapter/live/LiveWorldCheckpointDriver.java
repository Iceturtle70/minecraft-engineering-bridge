package net.engineeringbridge.adapter.live;

import net.engineeringbridge.gameplay.Position3D;
import net.engineeringbridge.testing.TickControlResult;
import net.engineeringbridge.world.WorldCheckpointSummary;
import net.engineeringbridge.world.WorldRollbackResult;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.ItemEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.ServerTickManager;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.world.GameMode;

import java.util.*;

/**
 * Handles deterministic in-memory world region checkpoints, instant rollbacks, and ServerTickManager control.
 */
public final class LiveWorldCheckpointDriver {
    private static final int MAX_CHECKPOINTS = 16;
    private static final int MAX_VOLUME = 32768;

    private record SavedBlock(BlockState state, NbtCompound beNbt) {}

    private record SavedPlayer(
        double x,
        double y,
        double z,
        float yaw,
        float pitch,
        int selectedSlot,
        GameMode gameMode,
        List<ItemStack> inventoryCopy
    ) {}

    private record CheckpointRecord(
        WorldCheckpointSummary summary,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        String dimensionKey,
        SavedBlock[] blocks,
        SavedPlayer player
    ) {}

    private final Map<String, CheckpointRecord> checkpoints = new LinkedHashMap<>(16, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, CheckpointRecord> eldest) {
            return size() > MAX_CHECKPOINTS;
        }
    };

    public synchronized WorldCheckpointSummary createCheckpoint(
        String checkpointId,
        int minX,
        int minY,
        int minZ,
        int maxX,
        int maxY,
        int maxZ,
        boolean includePlayer
    ) {
        String id = (checkpointId == null || checkpointId.isBlank()) ? "cp_" + System.currentTimeMillis() : checkpointId.trim();
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null || client.player == null) {
            return WorldCheckpointSummary.failed(id, "Player not in game");
        }
        IntegratedServer server = client.getServer();
        if (server == null) {
            return WorldCheckpointSummary.failed(id, "Region checkpoints require IntegratedServer authority");
        }

        int x1 = Math.min(minX, maxX);
        int x2 = Math.max(minX, maxX);
        int y1 = Math.max(-64, Math.min(minY, maxY));
        int y2 = Math.min(320, Math.max(minY, maxY));
        int z1 = Math.min(minZ, maxZ);
        int z2 = Math.max(minZ, maxZ);

        int dx = x2 - x1 + 1;
        int dy = y2 - y1 + 1;
        int dz = z2 - z1 + 1;
        long vol = (long) dx * dy * dz;
        if (vol > MAX_VOLUME) {
            return WorldCheckpointSummary.failed(id, "Volume too large: " + vol + " > " + MAX_VOLUME);
        }

        try {
            CheckpointRecord rec = LiveThreadExecutor.runOnServerSync(server, () -> {
                ServerWorld sw = server.getWorld(client.world.getRegistryKey());
                if (sw == null) {
                    return null;
                }
                var reg = sw.getRegistryManager();
                SavedBlock[] saved = new SavedBlock[(int) vol];
                int idx = 0;
                int beCount = 0;
                BlockPos.Mutable mpos = new BlockPos.Mutable();
                for (int x = x1; x <= x2; x++) {
                    for (int y = y1; y <= y2; y++) {
                        for (int z = z1; z <= z2; z++) {
                            mpos.set(x, y, z);
                            BlockState st = sw.getBlockState(mpos);
                            BlockEntity be = sw.getBlockEntity(mpos);
                            NbtCompound nbt = null;
                            if (be != null) {
                                nbt = be.createNbtWithIdentifyingData(reg);
                                beCount++;
                            }
                            saved[idx++] = new SavedBlock(st, nbt);
                        }
                    }
                }

                SavedPlayer savedPlayer = null;
                if (includePlayer) {
                    ServerPlayerEntity sp = server.getPlayerManager().getPlayer(client.player.getUuid());
                    if (sp != null) {
                        var inv = sp.getInventory();
                        List<ItemStack> invCopy = new ArrayList<>(inv.size());
                        for (int i = 0; i < inv.size(); i++) {
                            invCopy.add(inv.getStack(i).copy());
                        }
                        savedPlayer = new SavedPlayer(
                            sp.getX(),
                            sp.getY(),
                            sp.getZ(),
                            sp.getYaw(),
                            sp.getPitch(),
                            inv.selectedSlot,
                            sp.interactionManager.getGameMode(),
                            invCopy
                        );
                    }
                }

                WorldCheckpointSummary summary = new WorldCheckpointSummary(
                    id,
                    new Position3D(x1, y1, z1),
                    new Position3D(x2, y2, z2),
                    (int) vol,
                    beCount,
                    savedPlayer != null,
                    sw.getTime(),
                    System.currentTimeMillis(),
                    true,
                    null
                );
                return new CheckpointRecord(
                    summary,
                    x1, y1, z1, x2, y2, z2,
                    sw.getRegistryKey().getValue().toString(),
                    saved,
                    savedPlayer
                );
            }, 10);

            if (rec == null) {
                return WorldCheckpointSummary.failed(id, "ServerWorld not available");
            }
            checkpoints.put(id, rec);
            return rec.summary();
        } catch (Exception e) {
            return WorldCheckpointSummary.failed(id, "Checkpoint capture failed: " + e.getMessage());
        }
    }

    public synchronized WorldRollbackResult rollbackCheckpoint(String checkpointId) {
        long startNs = System.nanoTime();
        CheckpointRecord rec = checkpoints.get(checkpointId);
        if (rec == null) {
            return WorldRollbackResult.failed(checkpointId, "Checkpoint not found: " + checkpointId);
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null || client.player == null) {
            return WorldRollbackResult.failed(checkpointId, "Player not in game");
        }
        IntegratedServer server = client.getServer();
        if (server == null) {
            return WorldRollbackResult.failed(checkpointId, "Rollback requires IntegratedServer authority");
        }

        try {
            return LiveThreadExecutor.runOnServerSync(server, () -> {
                ServerWorld sw = server.getWorld(client.world.getRegistryKey());
                if (sw == null) {
                    return WorldRollbackResult.failed(checkpointId, "ServerWorld not available");
                }
                var reg = sw.getRegistryManager();
                int idx = 0;
                int restoredBlocks = 0;
                int restoredBes = 0;
                BlockPos.Mutable mpos = new BlockPos.Mutable();
                for (int x = rec.minX(); x <= rec.maxX(); x++) {
                    for (int y = rec.minY(); y <= rec.maxY(); y++) {
                        for (int z = rec.minZ(); z <= rec.maxZ(); z++) {
                            SavedBlock sb = rec.blocks()[idx++];
                            mpos.set(x, y, z);
                            BlockState cur = sw.getBlockState(mpos);
                            BlockEntity curBe = sw.getBlockEntity(mpos);
                            if (curBe != null && (sb.beNbt() == null || !cur.equals(sb.state()))) {
                                sw.removeBlockEntity(mpos);
                            }
                            if (!cur.equals(sb.state()) || sb.beNbt() != null) {
                                sw.setBlockState(mpos, sb.state(), Block.NOTIFY_ALL | Block.FORCE_STATE);
                                restoredBlocks++;
                            }
                            if (sb.beNbt() != null) {
                                BlockEntity be = sw.getBlockEntity(mpos);
                                if (be != null) {
                                    be.read(sb.beNbt().copy(), reg);
                                    be.markDirty();
                                    sw.updateListeners(mpos, sb.state(), sb.state(), Block.NOTIFY_ALL);
                                    restoredBes++;
                                }
                            }
                        }
                    }
                }

                Box cleanupBox = new Box(
                    rec.minX() - 2.0, rec.minY() - 2.0, rec.minZ() - 2.0,
                    rec.maxX() + 3.0, rec.maxY() + 3.0, rec.maxZ() + 3.0
                );
                List<ItemEntity> dropped = sw.getEntitiesByClass(ItemEntity.class, cleanupBox, e -> true);
                for (ItemEntity itemEntity : dropped) {
                    itemEntity.discard();
                }

                boolean restoredPlayer = false;
                if (rec.player() != null) {
                    ServerPlayerEntity sp = server.getPlayerManager().getPlayer(client.player.getUuid());
                    if (sp != null) {
                        var p = rec.player();
                        var inv = sp.getInventory();
                        int count = Math.min(inv.size(), p.inventoryCopy().size());
                        for (int i = 0; i < count; i++) {
                            inv.setStack(i, p.inventoryCopy().get(i).copy());
                        }
                        inv.selectedSlot = p.selectedSlot();
                        sp.currentScreenHandler.sendContentUpdates();
                        sp.changeGameMode(p.gameMode());
                        sp.refreshPositionAndAngles(p.x(), p.y(), p.z(), p.yaw(), p.pitch());
                        sp.networkHandler.requestTeleport(p.x(), p.y(), p.z(), p.yaw(), p.pitch());
                        restoredPlayer = true;
                    }
                }

                long ms = Math.max(0L, (System.nanoTime() - startNs) / 1_000_000L);
                return new WorldRollbackResult(
                    true, checkpointId, restoredBlocks, restoredBes, restoredPlayer, dropped.size(), ms, null
                );
            }, 15);
        } catch (Exception e) {
            return WorldRollbackResult.failed(checkpointId, "Rollback failed: " + e.getMessage());
        }
    }

    public synchronized List<WorldCheckpointSummary> listCheckpoints() {
        List<WorldCheckpointSummary> out = new ArrayList<>(checkpoints.size());
        for (CheckpointRecord rec : checkpoints.values()) {
            out.add(rec.summary());
        }
        return out;
    }

    public TickControlResult controlTicks(String action, int ticks, float rate, boolean wait) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world == null) {
            return TickControlResult.failed(action, "Not in world");
        }
        IntegratedServer server = client.getServer();
        if (server == null) {
            return TickControlResult.failed(action, "Tick control requires IntegratedServer authority");
        }
        String act = action != null && !action.isBlank() ? action.trim().toUpperCase(Locale.ROOT) : "STATUS";

        try {
            record TickOp(boolean ok, boolean frozen, boolean stepping, boolean sprinting, float tickRate, long timeBefore, String err) {}

            TickOp initial = LiveThreadExecutor.runOnServerSync(server, () -> {
                ServerWorld sw = server.getWorld(client.world.getRegistryKey());
                ServerTickManager tm = server.getTickManager();
                long beforeTime = sw != null ? sw.getTime() : 0L;
                switch (act) {
                    case "STATUS" -> {}
                    case "FREEZE" -> tm.setFrozen(true);
                    case "UNFREEZE" -> {
                        tm.setFrozen(false);
                        tm.stopSprinting();
                    }
                    case "STEP" -> {
                        int n = Math.max(1, Math.min(ticks, 1200));
                        if (!tm.isFrozen()) {
                            tm.setFrozen(true);
                        }
                        tm.step(n);
                    }
                    case "SPRINT" -> {
                        int n = Math.max(1, Math.min(ticks, 6000));
                        tm.startSprint(n);
                    }
                    case "RATE" -> tm.setTickRate(Math.max(1.0f, Math.min(rate, 200.0f)));
                    default -> {
                        return new TickOp(false, tm.isFrozen(), tm.isStepping(), tm.isSprinting(), tm.getTickRate(), beforeTime, "Unsupported tick action: " + act);
                    }
                }
                return new TickOp(true, tm.isFrozen(), tm.isStepping(), tm.isSprinting(), tm.getTickRate(), beforeTime, null);
            }, 5);

            if (!initial.ok()) {
                return TickControlResult.failed(act, initial.err());
            }

            if (wait && ("STEP".equals(act) || "SPRINT".equals(act))) {
                long deadline = System.currentTimeMillis() + 10000L;
                while (System.currentTimeMillis() < deadline) {
                    Thread.sleep(20L);
                    boolean stillBusy = LiveThreadExecutor.runOnServerSync(server, () -> {
                        ServerTickManager tm = server.getTickManager();
                        return "STEP".equals(act) ? tm.isStepping() : tm.isSprinting();
                    }, 3);
                    if (!stillBusy) {
                        break;
                    }
                }
            }

            return LiveThreadExecutor.runOnServerSync(server, () -> {
                ServerWorld sw = server.getWorld(client.world.getRegistryKey());
                ServerTickManager tm = server.getTickManager();
                long nowTime = sw != null ? sw.getTime() : initial.timeBefore();
                int advanced = (int) Math.max(0L, nowTime - initial.timeBefore());
                return new TickControlResult(
                    true,
                    act,
                    tm.isFrozen(),
                    tm.isStepping(),
                    tm.isSprinting(),
                    tm.getTickRate(),
                    nowTime,
                    advanced,
                    "Executed tick control " + act,
                    null
                );
            }, 5);
        } catch (Exception e) {
            return TickControlResult.failed(act, "Tick control failed: " + e.getMessage());
        }
    }
}
