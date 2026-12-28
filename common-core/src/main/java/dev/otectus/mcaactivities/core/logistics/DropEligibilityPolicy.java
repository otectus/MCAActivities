package dev.otectus.mcaactivities.core.logistics;

import java.util.UUID;

/**
 * Pure-Java eligibility policy governing when an abandoned ground drop may be collected by a villager.
 * Strictly enforces player priority, grace periods, death-drop protection, pickup delays, item ownership,
 * settlement boundaries, inventory capacity, and anti pickup/drop loop cooldowns.
 */
public final class DropEligibilityPolicy {

    public enum Verdict {
        ELIGIBLE,
        REJECT_INVALID_ENTITY,
        REJECT_PICKUP_DELAY,
        REJECT_PLAYER_DEATH_DROP,
        REJECT_OWNED_BY_OTHER_TARGET,
        REJECT_PLAYER_NEARBY,
        REJECT_GRACE_PERIOD,
        REJECT_VILLAGER_REDROP_COOLDOWN,
        REJECT_OUTSIDE_SETTLEMENT,
        REJECT_HAZARDOUS_LOCATION,
        REJECT_UNREACHABLE_OR_RESERVED,
        REJECT_NO_INVENTORY_SPACE,
        REJECT_ITEM_IGNORED
    }

    public record DropContext(
            boolean aliveAndValid,
            boolean hasPickupDelay,
            boolean infinitePickupDelay,
            int entityAgeTicks,
            boolean playerDeathDrop,
            boolean playerTossedOrOwned,
            UUID exclusiveTargetUuid,
            UUID villagerDropperUuid,
            long villagerDroppedAtTick,
            boolean playerNearDrop,
            boolean insideSettlementBounds,
            boolean inHazardOrFluid,
            boolean reservedByOther,
            boolean temporarilyUnreachable,
            boolean villagerHasSpaceForItem,
            boolean itemIgnoredByPolicy
    ) {}

    public record Config(
            int abandonedDropGraceTicks,
            int playerDropGraceTicks,
            boolean protectPlayerDeathDrops,
            int playerDeathDropGraceTicks,
            int sameVillagerRedropCooldownTicks,
            int peerVillagerRedropCooldownTicks,
            boolean respectSettlementBoundaries
    ) {
        public static final Config DEFAULT = new Config(200, 1200, true, 4800, 600, 100, true);
    }

    private DropEligibilityPolicy() {}

    public static Verdict evaluate(DropContext drop, UUID villagerId, long nowTick, Config cfg) {
        if (drop == null || !drop.aliveAndValid()) {
            return Verdict.REJECT_INVALID_ENTITY;
        }
        Config c = cfg != null ? cfg : Config.DEFAULT;

        if (drop.itemIgnoredByPolicy()) {
            return Verdict.REJECT_ITEM_IGNORED;
        }
        if (drop.hasPickupDelay() || drop.infinitePickupDelay()) {
            return Verdict.REJECT_PICKUP_DELAY;
        }
        if (drop.playerDeathDrop()) {
            if (c.protectPlayerDeathDrops() || drop.entityAgeTicks() < c.playerDeathDropGraceTicks()) {
                return Verdict.REJECT_PLAYER_DEATH_DROP;
            }
        }
        if (drop.exclusiveTargetUuid() != null && !drop.exclusiveTargetUuid().equals(villagerId)) {
            return Verdict.REJECT_OWNED_BY_OTHER_TARGET;
        }
        if (drop.playerNearDrop()) {
            return Verdict.REJECT_PLAYER_NEARBY;
        }

        int requiredGrace = drop.playerTossedOrOwned()
                ? Math.max(20, c.playerDropGraceTicks())
                : Math.max(0, c.abandonedDropGraceTicks());
        if (drop.entityAgeTicks() < requiredGrace) {
            return Verdict.REJECT_GRACE_PERIOD;
        }

        if (drop.villagerDropperUuid() != null && drop.villagerDroppedAtTick() != Long.MIN_VALUE) {
            long elapsed = Math.max(0L, nowTick - drop.villagerDroppedAtTick());
            boolean sameVillager = drop.villagerDropperUuid().equals(villagerId);
            long cooldown = sameVillager ? c.sameVillagerRedropCooldownTicks() : c.peerVillagerRedropCooldownTicks();
            if (elapsed < cooldown) {
                return Verdict.REJECT_VILLAGER_REDROP_COOLDOWN;
            }
        }

        if (c.respectSettlementBoundaries() && !drop.insideSettlementBounds()) {
            return Verdict.REJECT_OUTSIDE_SETTLEMENT;
        }
        if (drop.inHazardOrFluid()) {
            return Verdict.REJECT_HAZARDOUS_LOCATION;
        }
        if (drop.reservedByOther() || drop.temporarilyUnreachable()) {
            return Verdict.REJECT_UNREACHABLE_OR_RESERVED;
        }
        if (!drop.villagerHasSpaceForItem()) {
            return Verdict.REJECT_NO_INVENTORY_SPACE;
        }
        return Verdict.ELIGIBLE;
    }
}
