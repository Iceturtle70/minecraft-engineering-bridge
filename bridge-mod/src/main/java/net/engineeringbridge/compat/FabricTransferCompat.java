package net.engineeringbridge.compat;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.engineeringbridge.server.SimpleJsonParser;
import net.engineeringbridge.world.perception.ContainerSlotSummary;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.command.argument.ItemStringReader;
import net.minecraft.component.ComponentChanges;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.AbstractNbtList;
import net.minecraft.nbt.AbstractNbtNumber;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtFloat;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtString;
import net.minecraft.nbt.StringNbtReader;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * Isolated compatibility layer for Fabric Transfer API (ItemStorage.SIDED),
 * BlockEntity NBT serialization, and 1.21.1 ItemStack Data Component SNBT conversion.
 */
public final class FabricTransferCompat {
    private static final Logger LOGGER = Logger.getLogger("FabricTransferCompat");
    private static final int MAX_NBT_DEPTH = 32;
    private static final int MAX_NBT_JSON_CHARS = 524288;

    public record TransferStorageResult(
        boolean found,
        int totalViews,
        String resolvedSide,
        List<ContainerSlotSummary> nonEmptySlots,
        String storageClass
    ) {
        public static TransferStorageResult notFound() {
            return new TransferStorageResult(false, 0, null, List.of(), null);
        }
    }

    private FabricTransferCompat() {}

    public static boolean isTransferApiAvailable() {
        try {
            FabricLoader loader = FabricLoader.getInstance();
            return loader != null && loader.isModLoaded("fabric-transfer-api-v1");
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static TransferStorageResult inspectItemStorage(
        World world,
        BlockPos pos,
        Direction requestedSide,
        int maxViews
    ) {
        if (world == null || pos == null || !isTransferApiAvailable()) {
            return TransferStorageResult.notFound();
        }
        try {
            return TransferLookupImpl.inspect(world, pos, requestedSide, maxViews);
        } catch (Throwable t) {
            LOGGER.warning("[FabricTransferCompat] Failed to query ItemStorage.SIDED at " + pos + ": " + t.getMessage());
            return TransferStorageResult.notFound();
        }
    }

    public static String encodeComponentsSnbt(ItemStack stack, RegistryWrapper.WrapperLookup lookup) {
        if (stack == null || stack.isEmpty()) {
            return null;
        }
        ComponentChanges changes = stack.getComponentChanges();
        if (changes == null || changes.isEmpty()) {
            return null;
        }
        try {
            var ops = (lookup != null) ? lookup.getOps(NbtOps.INSTANCE) : NbtOps.INSTANCE;
            return ComponentChanges.CODEC.encodeStart(ops, changes)
                .result()
                .map(NbtElement::toString)
                .orElse(null);
        } catch (Throwable t) {
            LOGGER.warning("[FabricTransferCompat] Failed to encode ItemStack components: " + t.getMessage());
            return null;
        }
    }

    public static ComponentChanges parseComponentChanges(
        String itemId,
        String componentsSnbt,
        RegistryWrapper.WrapperLookup lookup
    ) {
        if (componentsSnbt == null || componentsSnbt.isBlank()) {
            return ComponentChanges.EMPTY;
        }
        if (lookup == null) {
            throw new IllegalArgumentException("RegistryWrapper.WrapperLookup is required to parse components_snbt");
        }
        String trimmed = componentsSnbt.trim();
        if (trimmed.startsWith("[")) {
            try {
                ItemStringReader reader = new ItemStringReader(lookup);
                StringReader sr = new StringReader(itemId + trimmed);
                ItemStringReader.ItemResult result = reader.consume(sr);
                sr.skipWhitespace();
                if (sr.canRead()) {
                    throw new IllegalArgumentException("Unexpected trailing text in components_snbt at position " + sr.getCursor());
                }
                return result.components();
            } catch (CommandSyntaxException e) {
                throw new IllegalArgumentException("Invalid components_snbt syntax: " + e.getMessage(), e);
            }
        }
        if (trimmed.startsWith("{")) {
            try {
                NbtCompound nbt = StringNbtReader.parse(trimmed);
                return ComponentChanges.CODEC.parse(lookup.getOps(NbtOps.INSTANCE), nbt)
                    .getOrThrow(msg -> new IllegalArgumentException("Invalid components_snbt: " + msg));
            } catch (CommandSyntaxException e) {
                throw new IllegalArgumentException("Invalid SNBT compound in components_snbt: " + e.getMessage(), e);
            }
        }
        throw new IllegalArgumentException("components_snbt must start with '[' (item component syntax) or '{' (SNBT compound)");
    }

    public static String nbtToJson(NbtElement element) {
        if (element == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        appendNbtJson(element, sb, 0);
        return sb.toString();
    }

    private static void appendNbtJson(NbtElement element, StringBuilder sb, int depth) {
        if (element == null || depth > MAX_NBT_DEPTH || sb.length() > MAX_NBT_JSON_CHARS) {
            sb.append("null");
            return;
        }
        if (element instanceof NbtCompound compound) {
            sb.append('{');
            boolean first = true;
            for (String key : compound.getKeys()) {
                if (sb.length() > MAX_NBT_JSON_CHARS) {
                    break;
                }
                if (!first) {
                    sb.append(',');
                }
                first = false;
                sb.append('"').append(SimpleJsonParser.escape(key)).append("\":");
                appendNbtJson(compound.get(key), sb, depth + 1);
            }
            sb.append('}');
        } else if (element instanceof AbstractNbtList<?> list) {
            sb.append('[');
            boolean first = true;
            for (NbtElement item : list) {
                if (sb.length() > MAX_NBT_JSON_CHARS) {
                    break;
                }
                if (!first) {
                    sb.append(',');
                }
                first = false;
                appendNbtJson(item, sb, depth + 1);
            }
            sb.append(']');
        } else if (element instanceof NbtFloat f) {
            float val = f.floatValue();
            if (Float.isFinite(val)) {
                sb.append(val);
            } else {
                sb.append("null");
            }
        } else if (element instanceof NbtDouble d) {
            double val = d.doubleValue();
            if (Double.isFinite(val)) {
                sb.append(val);
            } else {
                sb.append("null");
            }
        } else if (element instanceof AbstractNbtNumber num) {
            sb.append(num.longValue());
        } else if (element instanceof NbtString str) {
            sb.append('"').append(SimpleJsonParser.escape(str.asString())).append('"');
        } else {
            sb.append('"').append(SimpleJsonParser.escape(element.asString())).append('"');
        }
    }

    /**
     * Separate nested class so Fabric Transfer API classes are only resolved when loaded.
     */
    private static final class TransferLookupImpl {
        static TransferStorageResult inspect(
            World world,
            BlockPos pos,
            Direction requestedSide,
            int maxViews
        ) {
            Storage<ItemVariant> storage = null;
            String resolvedSide = null;

            if (requestedSide != null) {
                storage = ItemStorage.SIDED.find(world, pos, requestedSide);
                if (storage != null) {
                    resolvedSide = requestedSide.getName();
                }
            } else {
                storage = ItemStorage.SIDED.find(world, pos, null);
                if (storage != null) {
                    resolvedSide = "null";
                } else {
                    for (Direction dir : Direction.values()) {
                        storage = ItemStorage.SIDED.find(world, pos, dir);
                        if (storage != null) {
                            resolvedSide = dir.getName();
                            break;
                        }
                    }
                }
            }

            if (storage == null) {
                return TransferStorageResult.notFound();
            }

            List<ContainerSlotSummary> nonEmpty = new ArrayList<>();
            int totalViews = 0;
            int limit = maxViews > 0 ? maxViews : 65536;

            for (StorageView<ItemVariant> view : storage) {
                if (totalViews >= limit) {
                    break;
                }
                if (view != null && !view.isResourceBlank() && view.getAmount() > 0) {
                    ItemVariant resource = view.getResource();
                    ItemStack sample = resource.toStack(1);
                    String itemId = Registries.ITEM.getId(sample.getItem()).toString();
                    int count = (int) Math.min(Integer.MAX_VALUE, view.getAmount());
                    long cap = view.getCapacity();
                    int maxCount = (cap > 0 && cap <= Integer.MAX_VALUE) ? (int) cap : sample.getMaxCount();
                    String name = sample.getName().getString();
                    nonEmpty.add(new ContainerSlotSummary(
                        totalViews,
                        itemId,
                        count,
                        maxCount,
                        name,
                        List.of(),
                        Map.of()
                    ));
                }
                totalViews++;
            }

            return new TransferStorageResult(
                true,
                totalViews,
                resolvedSide,
                nonEmpty,
                storage.getClass().getName()
            );
        }
    }
}
