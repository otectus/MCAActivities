package dev.otectus.mcaactivities.ai;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Reversible, crash- and chunk-unload-safe temporary visual prop handle for NPCs during fishing/meal activities.
 *
 * <p>Stamps every temporary prop stack with {@value #SUITE_TEMPORARY_PROP_TAG} and {@value #MCA_TEMPORARY_TAG}
 * (XM-003) so sibling loot/corpse systems never drop or duplicate temporary props, and persists the displaced
 * genuine stack in the entity's {@code PersistentData} ({@value #PERSISTENT_STASH_KEY}) so chunk unloads,
 * server crashes, and death events always restore the villager's real held item intact (MA-007).
 */
public final class TemporaryPropHandle {
    /** Shared temporary display-prop mark across the MCA add-on suite (XM-003). */
    public static final String SUITE_TEMPORARY_PROP_TAG = "mca_suite:temporary_prop";
    /** MCA's temporary equipment mark. */
    public static final String MCA_TEMPORARY_TAG = "mca:temporary";
    /** Persistent entity-data key holding the displaced original item across chunk unload / crash (MA-007). */
    public static final String PERSISTENT_STASH_KEY = "mcaactivities_temp_prop";

    private static final String KEY_HAND = "Hand";
    private static final String KEY_ORIGINAL = "Original";
    private static final String KEY_EMPTY = "Empty";

    private final InteractionHand hand;
    private final ItemStack originalStack;
    private boolean applied;

    public TemporaryPropHandle(InteractionHand hand, ItemStack originalStack) {
        this.hand = hand == null ? InteractionHand.MAIN_HAND : hand;
        this.originalStack = (originalStack == null || isTemporaryProp(originalStack))
                ? ItemStack.EMPTY
                : originalStack.copy();
    }

    /** Stamps a temporary prop stack with shared MCA-suite and MCA temporary markers. */
    public static ItemStack stampTemporaryProp(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack copy = stack.copy();
        CompoundTag tag = copy.getOrCreateTag();
        tag.putBoolean(SUITE_TEMPORARY_PROP_TAG, true);
        tag.putBoolean(MCA_TEMPORARY_TAG, true);
        return copy;
    }

    /** True if {@code stack} carries the shared MCA-suite or MCA temporary prop marker. */
    public static boolean isTemporaryProp(ItemStack stack) {
        if (stack == null || stack.isEmpty() || !stack.hasTag()) {
            return false;
        }
        CompoundTag tag = stack.getTag();
        return tag != null && (tag.getBoolean(SUITE_TEMPORARY_PROP_TAG) || tag.getBoolean(MCA_TEMPORARY_TAG));
    }

    public void apply(LivingEntity entity, ItemStack prop) {
        if (entity == null || !entity.isAlive() || prop == null || prop.isEmpty()) return;
        CompoundTag persistent = entity.getPersistentData();
        // Only write stash once so re-applying a prop never overwrites the real displaced item.
        if (!persistent.contains(PERSISTENT_STASH_KEY, Tag.TAG_COMPOUND)) {
            CompoundTag stash = new CompoundTag();
            stash.putString(KEY_HAND, hand.name());
            if (originalStack.isEmpty()) {
                stash.putBoolean(KEY_EMPTY, true);
            } else {
                stash.putBoolean(KEY_EMPTY, false);
                stash.put(KEY_ORIGINAL, originalStack.save(new CompoundTag()));
            }
            persistent.put(PERSISTENT_STASH_KEY, stash);
        }
        entity.setItemInHand(hand, stampTemporaryProp(prop));
        this.applied = true;
    }

    public void restore(LivingEntity entity) {
        if (entity == null) return;
        if (restoreFromPersistentData(entity)) {
            this.applied = false;
            return;
        }
        if (!applied) return;
        ItemStack current = entity.getItemInHand(hand);
        if (current.isEmpty() || isTemporaryProp(current)) {
            entity.setItemInHand(hand, originalStack.copy());
        }
        this.applied = false;
    }

    /**
     * Restores any persisted displaced main/off-hand stack from {@code entity.getPersistentData()}
     * and clears the stash marker. Safe to call on activity exit, entity join (when not in an
     * active activity), or {@code LivingDeathEvent} at {@code EventPriority.HIGHEST}.
     */
    public static boolean restoreFromPersistentData(LivingEntity entity) {
        if (entity == null) return false;
        CompoundTag persistent = entity.getPersistentData();
        if (!persistent.contains(PERSISTENT_STASH_KEY, Tag.TAG_COMPOUND)) {
            return false;
        }
        CompoundTag stash = persistent.getCompound(PERSISTENT_STASH_KEY);
        InteractionHand savedHand = InteractionHand.MAIN_HAND;
        try {
            if (stash.contains(KEY_HAND, Tag.TAG_STRING)) {
                savedHand = InteractionHand.valueOf(stash.getString(KEY_HAND));
            }
        } catch (IllegalArgumentException ignored) {
            savedHand = InteractionHand.MAIN_HAND;
        }
        ItemStack restored = stash.getBoolean(KEY_EMPTY)
                ? ItemStack.EMPTY
                : (stash.contains(KEY_ORIGINAL, Tag.TAG_COMPOUND)
                ? ItemStack.of(stash.getCompound(KEY_ORIGINAL))
                : ItemStack.EMPTY);

        ItemStack current = entity.getItemInHand(savedHand);
        if (current.isEmpty() || isTemporaryProp(current)) {
            entity.setItemInHand(savedHand, restored);
        }
        persistent.remove(PERSISTENT_STASH_KEY);
        return true;
    }

    public boolean isApplied() {
        return applied;
    }
}
