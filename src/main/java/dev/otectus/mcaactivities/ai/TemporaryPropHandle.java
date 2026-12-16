package dev.otectus.mcaactivities.ai;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Reversible temporary visual prop handle for NPCs during fishing/meal activities.
 * Never consumes real inventory items, never drops temporary props, and always restores original stack on exit.
 */
public final class TemporaryPropHandle {
    private final InteractionHand hand;
    private final ItemStack originalStack;
    private boolean applied;

    public TemporaryPropHandle(InteractionHand hand, ItemStack originalStack) {
        this.hand = hand;
        this.originalStack = originalStack == null ? ItemStack.EMPTY : originalStack.copy();
    }

    public void apply(LivingEntity entity, ItemStack prop) {
        if (entity == null || !entity.isAlive()) return;
        entity.setItemInHand(hand, prop.copy());
        this.applied = true;
    }

    public void restore(LivingEntity entity) {
        if (!applied || entity == null) return;
        entity.setItemInHand(hand, originalStack.copy());
        this.applied = false;
    }

    public boolean isApplied() {
        return applied;
    }
}
