package dev.otectus.mcaactivities.ai;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * Reversible, crash-safe temporary visual prop handle for NPCs during fishing/meal activities (XM-003, MA-007).
 *
 * <p>On NeoForge 1.21.1 every temporary prop stack is stamped with {@code mca_suite:temporary_prop = true}
 * in {@link DataComponents#CUSTOM_DATA} and MCA's {@code mca:temporary} data component (when registered),
 * so sibling mods (MCA: Crime, Townstead, MCA death drops) never confiscate, dupe, or drop display props.
 * The displaced original stack is persisted in {@code entity.getPersistentData()} so chunk unloads,
 * restarts, and {@code LivingDeathEvent} (at {@code EventPriority.HIGHEST}) restore it reliably.
 */
public final class TemporaryPropHandle {
    public static final String SUITE_TEMP_PROP_TAG = "mca_suite:temporary_prop";
    public static final String MCA_TEMP_TAG = "mca:temporary";
    public static final String PERSISTENT_KEY = "mcaactivities_temp_prop";

    private static volatile boolean mcaTemporaryResolved;
    private static volatile DataComponentType<?> mcaTemporaryComponent;

    private final InteractionHand hand;
    private final ItemStack originalStack;
    private boolean applied;

    public TemporaryPropHandle(InteractionHand hand, ItemStack originalStack) {
        this.hand = hand;
        this.originalStack = originalStack == null ? ItemStack.EMPTY : originalStack.copy();
    }

    /** Marks a stack copy as a non-transferable, non-droppable temporary visual prop (XM-003). */
    public static ItemStack markTemporaryProp(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copy();
        CustomData.update(DataComponents.CUSTOM_DATA, copy, tag -> {
            tag.putBoolean(SUITE_TEMP_PROP_TAG, true);
            tag.putBoolean(MCA_TEMP_TAG, true);
        });
        applyMcaTemporaryComponent(copy);
        return copy;
    }

    /** True if {@code stack} carries the shared suite or MCA temporary display-prop mark. */
    public static boolean isTemporaryProp(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data != null) {
            CompoundTag tag = data.copyTag();
            if (tag.getBoolean(SUITE_TEMP_PROP_TAG) || tag.getBoolean(MCA_TEMP_TAG)) {
                return true;
            }
        }
        DataComponentType<?> comp = resolveMcaTemporaryComponent();
        return comp != null && Boolean.TRUE.equals(stack.get(comp));
    }

    @SuppressWarnings("unchecked")
    private static void applyMcaTemporaryComponent(ItemStack stack) {
        DataComponentType<?> comp = resolveMcaTemporaryComponent();
        if (comp != null) {
            try {
                stack.set((DataComponentType<Boolean>) comp, Boolean.TRUE);
            } catch (Throwable ignored) {
                // Keep CUSTOM_DATA mark intact if component type differs in a future MCA build.
            }
        }
    }

    private static DataComponentType<?> resolveMcaTemporaryComponent() {
        if (!mcaTemporaryResolved) {
            try {
                mcaTemporaryComponent = BuiltInRegistries.DATA_COMPONENT_TYPE.get(
                        ResourceLocation.fromNamespaceAndPath("mca", "temporary"));
            } catch (Throwable ignored) {
                mcaTemporaryComponent = null;
            }
            mcaTemporaryResolved = true;
        }
        return mcaTemporaryComponent;
    }

    public void apply(LivingEntity entity, ItemStack prop) {
        if (entity == null || !entity.isAlive()) return;
        CompoundTag persistent = entity.getPersistentData();
        // Only record the displaced original once so re-applying a prop never overwrites the real item with a prop
        if (!persistent.contains(PERSISTENT_KEY)) {
            CompoundTag rec = new CompoundTag();
            rec.putString("Hand", hand.name());
            if (!originalStack.isEmpty() && !isTemporaryProp(originalStack)) {
                Tag encoded = originalStack.saveOptional(entity.registryAccess());
                if (encoded instanceof CompoundTag itemTag && !itemTag.isEmpty()) {
                    rec.put("Original", itemTag);
                }
            }
            persistent.put(PERSISTENT_KEY, rec);
        }
        entity.setItemInHand(hand, markTemporaryProp(prop));
        this.applied = true;
    }

    public void restore(LivingEntity entity) {
        if (entity == null) return;
        if (applied) {
            entity.setItemInHand(hand, originalStack.copy());
            this.applied = false;
        }
        entity.getPersistentData().remove(PERSISTENT_KEY);
    }

    /**
     * Crash/unload/death-safe recovery: restores any persisted displaced stack and strips orphaned temporary props.
     */
    public static boolean restoreFromPersistentData(LivingEntity entity) {
        if (entity == null) return false;
        boolean restored = false;
        CompoundTag persistent = entity.getPersistentData();
        if (persistent.contains(PERSISTENT_KEY, CompoundTag.TAG_COMPOUND)) {
            CompoundTag rec = persistent.getCompound(PERSISTENT_KEY);
            InteractionHand targetHand = InteractionHand.MAIN_HAND;
            try {
                String h = rec.getString("Hand");
                if (!h.isEmpty()) targetHand = InteractionHand.valueOf(h);
            } catch (IllegalArgumentException ignored) {
            }
            ItemStack orig = rec.contains("Original", CompoundTag.TAG_COMPOUND)
                    ? ItemStack.parseOptional(entity.registryAccess(), rec.getCompound("Original"))
                    : ItemStack.EMPTY;
            entity.setItemInHand(targetHand, orig);
            persistent.remove(PERSISTENT_KEY);
            restored = true;
        }
        for (InteractionHand h : InteractionHand.values()) {
            if (isTemporaryProp(entity.getItemInHand(h))) {
                entity.setItemInHand(h, ItemStack.EMPTY);
                restored = true;
            }
        }
        return restored;
    }

    public boolean isApplied() {
        return applied;
    }
}
