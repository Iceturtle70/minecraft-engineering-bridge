package net.engineeringbridge.compat;

import net.engineeringbridge.gameplay.AccessorySlotSummary;
import net.engineeringbridge.gameplay.ItemStackSummary;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.ItemEnchantmentsComponent;
import net.minecraft.component.type.LoreComponent;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.registry.RegistryWrapper;

import java.lang.reflect.Method;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/**
 * Optional Accessories & Trinkets compatibility via dynamic reflection.
 * Does not depend at compile time on accessories or trinkets mod classes.
 */
public final class ExternalAccessoriesCompat {
    private static final Logger LOGGER = Logger.getLogger("ExternalAccessoriesCompat");

    public enum Provider { NONE, ACCESSORIES, TRINKETS }

    private static boolean initialized = false;
    private static Provider provider = Provider.NONE;
    private static Method accessoriesGetOptionally;
    private static Method accessoriesGetAllEquipped;
    private static Method accessoriesSlotReference;
    private static Method accessoriesStack;

    private static Method trinketsGetComponent;
    private static Method trinketsForEach;

    private ExternalAccessoriesCompat() {}

    private static synchronized void init() {
        if (initialized) return;
        initialized = true;

        FabricLoader loader = FabricLoader.getInstance();
        boolean hasAccessories = loader != null && loader.isModLoaded("accessories");
        boolean hasTrinkets = loader != null && loader.isModLoaded("trinkets");

        if (hasAccessories) {
            provider = Provider.ACCESSORIES;
            try {
                Class<?> capabilityClass = Class.forName("io.wispforest.accessories.api.AccessoriesCapability");
                accessoriesGetOptionally = capabilityClass.getMethod("getOptionally", LivingEntity.class);
                accessoriesGetAllEquipped = capabilityClass.getMethod("getAllEquipped");

                Class<?> slotEntryRefClass = Class.forName("io.wispforest.accessories.api.slot.SlotEntryReference");
                accessoriesStack = slotEntryRefClass.getMethod("stack");
                try {
                    accessoriesSlotReference = slotEntryRefClass.getMethod("reference");
                } catch (Exception ignored) {}
                LOGGER.info("[AccessoriesCompat] Successfully initialized Accessories API reflection provider.");
                return;
            } catch (Exception e) {
                LOGGER.warning("[AccessoriesCompat] Failed to initialize Accessories reflection: " + e.getMessage());
            }
        }

        if (hasTrinkets) {
            provider = Provider.TRINKETS;
            try {
                Class<?> trinketsApiClass = Class.forName("dev.emi.trinkets.api.TrinketsApi");
                trinketsGetComponent = trinketsApiClass.getMethod("getTrinketComponent", LivingEntity.class);
                Class<?> componentClass = Class.forName("dev.emi.trinkets.api.TrinketComponent");
                trinketsForEach = componentClass.getMethod("forEach", BiConsumer.class);
                LOGGER.info("[AccessoriesCompat] Successfully initialized Trinkets API reflection provider.");
                return;
            } catch (Exception e) {
                LOGGER.warning("[AccessoriesCompat] Failed to initialize Trinkets reflection: " + e.getMessage());
            }
        }

        provider = Provider.NONE;
    }

    public static Provider getActiveProvider() {
        init();
        return provider;
    }

    public static List<AccessorySlotSummary> getEquippedAccessories(LivingEntity entity) {
        if (entity == null) return Collections.emptyList();
        init();
        if (provider == Provider.NONE) return Collections.emptyList();

        List<AccessorySlotSummary> result = new ArrayList<>();
        try {
            if (provider == Provider.ACCESSORIES && accessoriesGetOptionally != null) {
                Optional<?> capOpt = (Optional<?>) accessoriesGetOptionally.invoke(null, entity);
                if (capOpt != null && capOpt.isPresent()) {
                    Object capability = capOpt.get();
                    List<?> entries = (List<?>) accessoriesGetAllEquipped.invoke(capability);
                    int idx = 0;
                    for (Object entry : entries) {
                        ItemStack stack = (ItemStack) accessoriesStack.invoke(entry);
                        String slotName = "accessory_" + idx;
                        if (accessoriesSlotReference != null) {
                            try {
                                Object ref = accessoriesSlotReference.invoke(entry);
                                if (ref != null) slotName = ref.toString();
                            } catch (Exception ignored) {}
                        }
                        if (stack != null && !stack.isEmpty()) {
                            result.add(new AccessorySlotSummary("accessories", slotName, idx, convertStack(stack)));
                        }
                        idx++;
                    }
                }
            } else if (provider == Provider.TRINKETS && trinketsGetComponent != null) {
                Optional<?> compOpt = (Optional<?>) trinketsGetComponent.invoke(null, entity);
                if (compOpt != null && compOpt.isPresent()) {
                    Object component = compOpt.get();
                    int[] counter = new int[]{0};
                    BiConsumer<Object, ItemStack> consumer = (slotRef, stack) -> {
                        if (stack != null && !stack.isEmpty()) {
                            String slotName = (slotRef != null) ? slotRef.toString() : ("trinket_" + counter[0]);
                            result.add(new AccessorySlotSummary("trinkets", slotName, counter[0], convertStack(stack)));
                        }
                        counter[0]++;
                    };
                    trinketsForEach.invoke(component, consumer);
                }
            }
        } catch (Exception e) {
            LOGGER.warning("[AccessoriesCompat] Error reading equipped accessories: " + e.getMessage());
        }
        return Collections.unmodifiableList(result);
    }

    public static boolean equipAccessory(LivingEntity entity, ItemStack stack, String targetSlotName) {
        if (entity == null || stack == null || stack.isEmpty()) return false;
        init();
        if (provider == Provider.NONE) return false;

        try {
            if (provider == Provider.ACCESSORIES && accessoriesGetOptionally != null) {
                Optional<?> capOpt = (Optional<?>) accessoriesGetOptionally.invoke(null, entity);
                if (capOpt != null && capOpt.isPresent()) {
                    Object capability = capOpt.get();
                    // Try capability.equip(stack) if available
                    for (Method m : capability.getClass().getMethods()) {
                        if (m.getName().equals("equip") && m.getParameterCount() == 1) {
                            Object res = m.invoke(capability, stack);
                            if (res instanceof Boolean b && b) return true;
                        }
                    }
                    // Or iterate SlotEntryReferences
                    List<?> entries = (List<?>) accessoriesGetAllEquipped.invoke(capability);
                    for (Object entry : entries) {
                        try {
                            Method setStackMethod = entry.getClass().getMethod("setStack", ItemStack.class);
                            setStackMethod.invoke(entry, stack);
                            return true;
                        } catch (Exception ignored) {}
                    }
                }
            } else if (provider == Provider.TRINKETS && trinketsGetComponent != null) {
                Optional<?> compOpt = (Optional<?>) trinketsGetComponent.invoke(null, entity);
                if (compOpt != null && compOpt.isPresent()) {
                    Object component = compOpt.get();
                    for (Method m : component.getClass().getMethods()) {
                        if (m.getName().equals("equipArtifact") || m.getName().equals("equip")) {
                            m.invoke(component, stack);
                            return true;
                        }
                    }
                }
            }
        } catch (Exception e) {
            LOGGER.warning("[AccessoriesCompat] Error equipping accessory: " + e.getMessage());
        }
        return false;
    }

    public static ItemStackSummary convertStack(ItemStack stack) {
        return convertStack(stack, null);
    }

    public static ItemStackSummary convertStack(ItemStack stack, RegistryWrapper.WrapperLookup lookup) {
        if (stack == null || stack.isEmpty()) {
            return ItemStackSummary.empty();
        }
        String itemId = Registries.ITEM.getId(stack.getItem()).toString();
        int count = stack.getCount();

        String customName = null;
        var nameComponent = stack.get(DataComponentTypes.CUSTOM_NAME);
        if (nameComponent != null) {
            customName = nameComponent.getString();
        }

        List<String> loreLines = new ArrayList<>();
        LoreComponent loreComp = stack.get(DataComponentTypes.LORE);
        if (loreComp != null) {
            for (var line : loreComp.lines()) {
                loreLines.add(line.getString());
            }
        }

        Boolean glintOverride = stack.get(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE);
        boolean glint = Boolean.TRUE.equals(glintOverride) || stack.hasGlint();

        Map<String, Integer> enchants = new HashMap<>();
        ItemEnchantmentsComponent enchComp = stack.get(DataComponentTypes.ENCHANTMENTS);
        if (enchComp != null) {
            for (var entry : enchComp.getEnchantmentEntries()) {
                String enchId = entry.getKey().getKey().map(k -> k.getValue().toString()).orElse("unknown");
                enchants.put(enchId, entry.getIntValue());
            }
        }

        String componentsSnbt = FabricTransferCompat.encodeComponentsSnbt(stack, lookup);
        return new ItemStackSummary(itemId, count, customName, loreLines, glint, enchants, componentsSnbt);
    }
}
