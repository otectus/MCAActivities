package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.logistics.DropEligibilityPolicy;
import dev.otectus.mcaactivities.core.logistics.ItemCategory;
import dev.otectus.mcaactivities.core.logistics.ItemClassificationEngine;
import dev.otectus.mcaactivities.core.logistics.ItemCollectionReservationTable;
import dev.otectus.mcaactivities.core.logistics.ItemDisposition;
import dev.otectus.mcaactivities.core.logistics.SortingRuleSpec;
import dev.otectus.mcaactivities.core.logistics.StorageRoutingScorer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.items.IItemHandler;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Server-authoritative autonomous villager item collection, dynamic sorting, storage routing,
 * composting, and safe waste disposal controller (Forge 1.20.1).
 *
 * <p>Guarantees zero item duplication, zero unintended item loss, full player priority,
 * bounded CPU overhead, and seamless Townstead / MCA / LocksReforged / standalone operation.
 */
public final class VillagerLogisticsController {
    public static final String NBT_PENDING_DELIVERIES = "mcaactivities:logistics_pending";

    private static final int MAX_ACCESSIBILITY_PROBES = 4;
    private static final int SHARED_LOGISTICS_CONTAINER_CAPACITY = 2;

    public enum Phase {
        IDLE,
        COLLECTING,
        DELIVERING_STORAGE,
        DELIVERING_COMPOSTER,
        DELIVERING_DISPOSAL
    }

    public static final class LogisticsState {
        public Phase phase = Phase.IDLE;
        public UUID targetDropId;
        public BlockPos targetPos;
        public long lastScanTick = Long.MIN_VALUE;
        public long cooldownUntilTick = Long.MIN_VALUE;
        public long fullStorageBackoffUntilTick = Long.MIN_VALUE;
        public String lastAction = "idle";
    }

    private record CandidateDrop(ItemEntity entity,
                                 ItemClassificationEngine.ClassificationResult classification,
                                 double score) {}

    private final ItemClassifierBridge classifier = new ItemClassifierBridge();
    private final ItemCollectionReservationTable reservations = new ItemCollectionReservationTable();
    private final Map<UUID, LogisticsState> states = new ConcurrentHashMap<>();
    private Supplier<List<SortingRuleSpec>> sortingRulesSupplier = List::of;

    private final AtomicInteger itemsCollected = new AtomicInteger();
    private final AtomicInteger itemsStored = new AtomicInteger();
    private final AtomicInteger itemsComposted = new AtomicInteger();
    private final AtomicInteger itemsDisposed = new AtomicInteger();
    private final AtomicInteger yieldedToPlayers = new AtomicInteger();
    private final AtomicInteger fullStorageDeferrals = new AtomicInteger();

    public void setSortingRulesSupplier(Supplier<List<SortingRuleSpec>> supplier) {
        this.sortingRulesSupplier = supplier != null ? supplier : List::of;
    }

    public ItemClassifierBridge classifier() { return classifier; }
    public ItemCollectionReservationTable reservations() { return reservations; }

    public LogisticsState stateOf(UUID id) {
        return states.computeIfAbsent(id, k -> new LogisticsState());
    }

    public int itemsCollected() { return itemsCollected.get(); }
    public int itemsStored() { return itemsStored.get(); }
    public int itemsComposted() { return itemsComposted.get(); }
    public int itemsDisposed() { return itemsDisposed.get(); }
    public int yieldedToPlayers() { return yieldedToPlayers.get(); }
    public int fullStorageDeferrals() { return fullStorageDeferrals.get(); }

    public void invalidateClassifierCaches() {
        classifier.invalidateCaches();
    }

    public void pruneExpired(long nowTick) {
        reservations.pruneExpired(nowTick);
    }

    public void onVillagerInterrupted(UUID mobId) {
        if (mobId == null) return;
        reservations.releaseVillager(mobId);
        LogisticsState st = states.get(mobId);
        if (st != null) {
            st.phase = Phase.IDLE;
            st.targetDropId = null;
            st.targetPos = null;
            st.lastAction = "interrupted_yield";
        }
    }

    public void releaseMob(UUID mobId) {
        if (mobId == null) return;
        reservations.releaseVillager(mobId);
        states.remove(mobId);
    }

    public void clearAll() {
        reservations.clear();
        states.clear();
        classifier.invalidateCaches();
    }

    /**
     * Returns true when this villager currently has an active logistics commitment (carrying
     * collected items awaiting delivery or actively walking to a reserved drop).
     */
    public boolean hasActiveLogisticsWork(Mob mob) {
        if (mob == null || !ActivitiesConfig.COMMON.enableItemLogistics.get()) return false;
        LogisticsState st = states.get(mob.getUUID());
        if (st != null && st.phase != Phase.IDLE) {
            return true;
        }
        return hasPendingDeliveries(mob);
    }

    /**
     * Executes one server-authoritative logistics step for an eligible villager.
     *
     * @return {@code true} if the villager actively performed or is navigating for a logistics task.
     */
    public boolean tickLogistics(ServerLevel level,
                                 Mob mob,
                                 SettlementSurvivalCoordinator.SettlementCache cache,
                                 VillagerNavigationController nav,
                                 CompatHub compatHub,
                                 boolean isGuardOrNocturnal) {
        if (level == null || mob == null || cache == null || nav == null) return false;
        if (!ActivitiesConfig.COMMON.enableItemLogistics.get()) return false;
        if (TownsteadDeepBridge.isActivelyConsuming(mob)) return false;

        String age = McaCompat.getAgeGroup(mob);
        if (mob.isBaby() || "child".equals(age) || "toddler".equals(age) || "baby".equals(age)) {
            return false;
        }

        SimpleContainer inv = VillagerSurvivalController.getVillagerInventory(mob);
        if (inv == null) return false;

        long now = level.getGameTime();
        LogisticsState st = stateOf(mob.getUUID());
        List<SortingRuleSpec> rules = sortingRulesSupplier.get();

        // 1. Always finish delivering items we already picked up before scanning for more drops
        reconcilePendingDeliveries(mob, inv);
        if (hasPendingDeliveries(mob)) {
            if (st.fullStorageBackoffUntilTick != Long.MIN_VALUE && now < st.fullStorageBackoffUntilTick) {
                st.phase = Phase.IDLE;
                return false;
            }
            return executeDelivery(level, mob, inv, cache, nav, compatHub, st, rules, now);
        }

        // 2. If currently walking toward a reserved ground drop, continue & re-verify player priority
        if (st.phase == Phase.COLLECTING && st.targetDropId != null) {
            return continueCollection(level, mob, inv, cache, nav, compatHub, st, rules, now);
        }

        // Guards on active duty don't wander off patrol to tidy random clutter (though they still deliver if carrying)
        if (isGuardOrNocturnal) {
            return false;
        }

        // 3. Respect post-task cooldown & staggered scan interval
        if (st.cooldownUntilTick != Long.MIN_VALUE && now < st.cooldownUntilTick) {
            return false;
        }
        int scanInterval = ActivitiesConfig.COMMON.collectionScanIntervalTicks.get();
        if (st.lastScanTick != Long.MIN_VALUE && now - st.lastScanTick < scanInterval) {
            return false;
        }
        st.lastScanTick = now;

        // 4. Cap concurrent collectors per settlement so village doesn't turn into a vacuum swarm
        int maxCollectors = ActivitiesConfig.COMMON.maxActiveCollectorsPerSettlement.get();
        if (reservations.activeCollectorsInSettlement(cache.key, now) >= maxCollectors) {
            return false;
        }

        // 5. Scan bounded nearby ground drops & pick best eligible target
        Optional<CandidateDrop> chosenOpt = scanForBestDrop(level, mob, inv, cache, nav, compatHub, rules, now);
        if (chosenOpt.isEmpty()) {
            st.phase = Phase.IDLE;
            st.targetDropId = null;
            st.targetPos = null;
            return false;
        }

        CandidateDrop chosen = chosenOpt.get();
        ItemEntity drop = chosen.entity();
        if (!reservations.tryEnterCollectorSlot(mob.getUUID(), cache.key, maxCollectors, now, 240L)) {
            return false;
        }
        if (!reservations.tryReserveItem(drop.getUUID(), mob.getUUID(), cache.key, now, 200L)) {
            reservations.releaseVillager(mob.getUUID());
            return false;
        }

        st.phase = Phase.COLLECTING;
        st.targetDropId = drop.getUUID();
        st.targetPos = drop.blockPosition().immutable();
        return continueCollection(level, mob, inv, cache, nav, compatHub, st, rules, now);
    }

    private boolean continueCollection(ServerLevel level,
                                       Mob mob,
                                       SimpleContainer inv,
                                       SettlementSurvivalCoordinator.SettlementCache cache,
                                       VillagerNavigationController nav,
                                       CompatHub compatHub,
                                       LogisticsState st,
                                       List<SortingRuleSpec> rules,
                                       long now) {
        Entity ent = st.targetDropId != null ? level.getEntity(st.targetDropId) : null;
        if (!(ent instanceof ItemEntity drop) || !drop.isAlive() || drop.isRemoved() || drop.getItem().isEmpty()) {
            finishOrAbortCollection(mob.getUUID(), st, "drop_gone", now, false);
            return false;
        }

        // Re-validate eligibility EVERY step (if a player walks nearby while en route, immediately yield!)
        boolean insideSettlement = cache.isWithinSettlementBounds(
                drop.blockPosition(), ActivitiesConfig.COMMON.settlementBoundaryMargin.get());
        boolean hasSpace = canAcceptAny(inv, drop.getItem());
        boolean ignored = classifier.isConfigBlacklistedOrIgnored(drop.getItem(), rules);
        DropEligibilityPolicy.DropContext dCtx = DropOriginTracker.buildContext(
                level, drop, insideSettlement,
                reservations.isReservedByOther(drop.getUUID(), mob.getUUID(), now),
                nav.isTargetTemporarilyUnreachable(level, mob, drop.blockPosition(), now),
                hasSpace, ignored);

        DropEligibilityPolicy.Verdict verdict = DropEligibilityPolicy.evaluate(
                dCtx, mob.getUUID(), now, DropOriginTracker.currentConfig());
        if (verdict != DropEligibilityPolicy.Verdict.ELIGIBLE) {
            if (verdict == DropEligibilityPolicy.Verdict.REJECT_PLAYER_NEARBY) {
                yieldedToPlayers.incrementAndGet();
                mob.getNavigation().stop();
            }
            finishOrAbortCollection(mob.getUUID(), st, "yield_" + verdict.name().toLowerCase(Locale.ROOT), now, false);
            return false;
        }

        // Refresh reservation TTL while actively moving
        reservations.tryReserveItem(drop.getUUID(), mob.getUUID(), cache.key, now, 160L);

        BlockPos dropPos = drop.blockPosition();
        if (mob.distanceToSqr(drop) <= 5.25
                && SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), dropPos, compatHub)) {
            return performPickup(level, mob, inv, drop, st, now);
        }

        BlockPos stand = SafePositionValidator.isSafeStandingPos(level, mob, dropPos, compatHub)
                ? dropPos
                : findAdjacentStandingTile(level, mob, dropPos, compatHub).orElse(dropPos);
        if (nav.navigateIfNeeded(level, mob, dropPos, stand, "collect_drop",
                "drop:" + drop.getUUID(), 1, 0.60, 1, now, 140L)) {
            st.targetPos = dropPos.immutable();
            st.lastAction = "walking_to_drop:" + itemIdOf(drop.getItem());
            return true;
        }

        // Target became unreachable -> mark & abort cleanly
        nav.markTargetUnreachable(level, mob, dropPos, now, 300);
        finishOrAbortCollection(mob.getUUID(), st, "drop_unreachable", now, false);
        return false;
    }

    private boolean performPickup(ServerLevel level,
                                  Mob mob,
                                  SimpleContainer inv,
                                  ItemEntity drop,
                                  LogisticsState st,
                                  long now) {
        if (!drop.isAlive() || drop.isRemoved()) return false;
        ItemStack ground = drop.getItem();
        if (ground.isEmpty()) return false;

        String itemId = itemIdOf(ground);
        int origCount = ground.getCount();
        ItemStack remainder = inv.addItem(ground.copy());
        int taken = origCount - remainder.getCount();
        if (taken <= 0) {
            finishOrAbortCollection(mob.getUUID(), st, "inventory_full", now, false);
            return false;
        }

        mob.getLookControl().setLookAt(drop, 30.0f, 30.0f);
        mob.swing(InteractionHand.MAIN_HAND);
        mob.take(drop, taken);
        if (remainder.isEmpty()) {
            drop.discard();
        } else {
            drop.setItem(remainder);
        }

        addPendingDelivery(mob, itemId, taken);
        itemsCollected.addAndGet(taken);
        reservations.releaseItem(drop.getUUID(), mob.getUUID());
        st.targetDropId = null;
        st.targetPos = null;
        st.phase = Phase.DELIVERING_STORAGE;
        st.lastAction = "collected:" + itemId + "x" + taken;
        return true;
    }

    private boolean executeDelivery(ServerLevel level,
                                    Mob mob,
                                    SimpleContainer inv,
                                    SettlementSurvivalCoordinator.SettlementCache cache,
                                    VillagerNavigationController nav,
                                    CompatHub compatHub,
                                    LogisticsState st,
                                    List<SortingRuleSpec> rules,
                                    long now) {
        int slot = findHighestPriorityPendingSlot(level, mob, inv, cache, rules);
        if (slot < 0) {
            clearAllPendingDeliveries(mob);
            finishOrAbortCollection(mob.getUUID(), st, "deliveries_complete", now, true);
            return false;
        }

        ItemStack stack = inv.getItem(slot);
        String itemId = itemIdOf(stack);
        int pendingQty = Math.min(stack.getCount(), getPendingDeliveryCount(mob, itemId));
        if (pendingQty <= 0) {
            removePendingDelivery(mob, itemId);
            return false;
        }

        ItemClassificationEngine.ClassificationResult cls = classifier.classify(level, stack, cache, rules);
        ItemDisposition disp = cls.disposition();

        if (disp == ItemDisposition.COMPOST) {
            st.phase = Phase.DELIVERING_COMPOSTER;
            if (deliverToComposter(level, mob, inv, slot, itemId, cache, nav, compatHub, st, now)) {
                return true;
            }
            // If all composters are currently full or unreachable, safely store in storage instead of losing item!
            disp = ItemDisposition.STORE;
        }

        if (disp == ItemDisposition.DISPOSE && cls.category() == ItemCategory.EXPLICIT_WASTE
                && !stack.isEnchanted() && !stack.hasCustomHoverName()) {
            st.phase = Phase.DELIVERING_DISPOSAL;
            if (deliverToDisposal(level, mob, inv, slot, itemId, pendingQty, cache, nav, compatHub, st, now)) {
                return true;
            }
            // If no disposal bin is reachable/available, preserve safely in storage (never destroy in thin air)
            disp = ItemDisposition.STORE;
        }

        st.phase = Phase.DELIVERING_STORAGE;
        if (deliverToStorage(level, mob, inv, slot, itemId, pendingQty, cls, cache, nav, compatHub, st, now)) {
            return true;
        }

        // All containers full or unreachable -> back off cleanly, keeping item safely in inventory (ZERO loss/loop!)
        st.fullStorageBackoffUntilTick = now + 200L;
        st.phase = Phase.IDLE;
        st.targetPos = null;
        if (st.lastAction == null || !st.lastAction.startsWith("deferred_")) {
            st.lastAction = "deferred_storage_full:" + itemId;
        }
        fullStorageDeferrals.incrementAndGet();
        reservations.releaseVillager(mob.getUUID());
        return false;
    }

    private boolean deliverToComposter(ServerLevel level,
                                       Mob mob,
                                       SimpleContainer inv,
                                       int slot,
                                       String itemId,
                                       SettlementSurvivalCoordinator.SettlementCache cache,
                                       VillagerNavigationController nav,
                                       CompatHub compatHub,
                                       LogisticsState st,
                                       long now) {
        if (cache.composters.isEmpty()) return false;

        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : cache.composters) {
            if (!level.isLoaded(pos)) continue;
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof ComposterBlock)) continue;
            int lvl = state.getValue(ComposterBlock.LEVEL);
            if (lvl == ComposterBlock.MAX_LEVEL) continue; // Currently processing to level 8
            if (LockAndAccessGuard.isBlockLocked(level, pos, compatHub)) continue;
            if (!TownsteadDeepBridge.mayAccess(level, mob, pos)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            int others = nav.crowdCoordinator().countOtherClaimants("composter:" + pos.asLong(), mob.getUUID(), now);
            if (others >= SHARED_LOGISTICS_CONTAINER_CAPACITY) continue;
            candidates.add(pos);
        }
        if (candidates.isEmpty()) return false;
        candidates.sort(Comparator.comparingDouble(p -> p.distSqr(mob.blockPosition())));

        Optional<BlockPos> bestOpt = pickFirstAccessiblePos(level, mob, candidates, nav, compatHub, now);
        if (bestOpt.isEmpty()) return false;

        BlockPos compPos = bestOpt.get();
        if (mob.blockPosition().distSqr(compPos) > 9.0
                || !SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), compPos, compatHub)) {
            BlockPos stand = findAdjacentStandingTile(level, mob, compPos, compatHub).orElse(compPos);
            if (nav.navigateIfNeeded(level, mob, compPos, stand, "composter",
                    "composter:" + compPos.asLong(), SHARED_LOGISTICS_CONTAINER_CAPACITY, 0.58, 2, now, 160L)) {
                st.targetPos = compPos.immutable();
                st.lastAction = "walking_composter:" + itemId;
                return true;
            }
            return false;
        }

        BlockState state = level.getBlockState(compPos);
        if (!(state.getBlock() instanceof ComposterBlock)) return false;
        int lvl = state.getValue(ComposterBlock.LEVEL);

        // Harvest finished bone meal first so the composter is ready again and bone meal is stored productively!
        if (lvl >= ComposterBlock.READY) {
            ComposterBlock.extractProduce(mob, state, level, compPos);
            mob.swing(InteractionHand.MAIN_HAND);
            state = level.getBlockState(compPos);
            lvl = state.getValue(ComposterBlock.LEVEL);
        }

        ItemStack stack = inv.getItem(slot);
        if (stack.isEmpty() || lvl >= ComposterBlock.MAX_LEVEL) return false;
        if (ComposterBlock.COMPOSTABLES.getFloat(stack.getItem()) <= 0.0f) return false;

        mob.getLookControl().setLookAt(compPos.getX() + 0.5, compPos.getY() + 0.7, compPos.getZ() + 0.5);
        mob.swing(InteractionHand.MAIN_HAND);

        int maxDeposit = Math.min(stack.getCount(), Math.min(4, getPendingDeliveryCount(mob, itemId)));
        int deposited = 0;
        for (int n = 0; n < maxDeposit; n++) {
            BlockState cur = level.getBlockState(compPos);
            if (!(cur.getBlock() instanceof ComposterBlock)) break;
            if (cur.getValue(ComposterBlock.LEVEL) >= ComposterBlock.MAX_LEVEL) break;
            ItemStack one = stack.copyWithCount(1);
            ComposterBlock.insertItem(mob, cur, level, one, compPos);
            stack.shrink(1);
            deposited++;
            if (stack.isEmpty()) {
                inv.setItem(slot, ItemStack.EMPTY);
                break;
            }
        }

        if (deposited > 0) {
            decrementPendingDelivery(mob, itemId, deposited);
            itemsComposted.addAndGet(deposited);
            st.lastAction = "composted:" + itemId + "x" + deposited + "@" + compPos.toShortString();
            if (!hasPendingDeliveries(mob)) {
                finishOrAbortCollection(mob.getUUID(), st, st.lastAction, now, true);
            }
            return true;
        }
        return false;
    }

    private boolean deliverToDisposal(ServerLevel level,
                                      Mob mob,
                                      SimpleContainer inv,
                                      int slot,
                                      String itemId,
                                      int pendingQty,
                                      SettlementSurvivalCoordinator.SettlementCache cache,
                                      VillagerNavigationController nav,
                                      CompatHub compatHub,
                                      LogisticsState st,
                                      long now) {
        if (cache.disposalReceptacles.isEmpty()) return false;
        ItemStack stack = inv.getItem(slot);
        if (stack.isEmpty()) return false;

        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : cache.disposalReceptacles) {
            if (!level.isLoaded(pos)) continue;
            if (LockAndAccessGuard.isBlockLocked(level, pos, compatHub)) continue;
            if (!TownsteadDeepBridge.mayAccess(level, mob, pos)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null && SettlementSurvivalCoordinator.isInspectableStorage(be)
                    && !containerCanAcceptAny(be, stack)) {
                continue;
            }
            candidates.add(pos);
        }
        if (candidates.isEmpty()) return false;
        candidates.sort(Comparator.comparingDouble(p -> p.distSqr(mob.blockPosition())));

        Optional<BlockPos> bestOpt = pickFirstAccessiblePos(level, mob, candidates, nav, compatHub, now);
        if (bestOpt.isEmpty()) return false;

        BlockPos dispPos = bestOpt.get();
        if (mob.blockPosition().distSqr(dispPos) > 9.0
                || !SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), dispPos, compatHub)) {
            BlockPos stand = findAdjacentStandingTile(level, mob, dispPos, compatHub).orElse(dispPos);
            if (nav.navigateIfNeeded(level, mob, dispPos, stand, "disposal",
                    "disposal:" + dispPos.asLong(), SHARED_LOGISTICS_CONTAINER_CAPACITY, 0.56, 2, now, 160L)) {
                st.targetPos = dispPos.immutable();
                st.lastAction = "walking_disposal:" + itemId;
                return true;
            }
            return false;
        }

        mob.getLookControl().setLookAt(dispPos.getX() + 0.5, dispPos.getY() + 0.5, dispPos.getZ() + 0.5);
        mob.swing(InteractionHand.MAIN_HAND);

        int move = Math.min(pendingQty, stack.getCount());
        BlockEntity be = level.getBlockEntity(dispPos);
        int disposedCount;
        if (be != null && SettlementSurvivalCoordinator.isInspectableStorage(be)) {
            ItemStack toInsert = stack.copyWithCount(move);
            ItemStack leftover = insertIntoBlockEntity(be, toInsert);
            disposedCount = move - leftover.getCount();
        } else if (LogisticsTags.isDesignatedDisposalBlock(level.getBlockState(dispPos))) {
            disposedCount = move;
            level.playSound(null, dispPos, SoundEvents.COMPOSTER_EMPTY, SoundSource.BLOCKS, 0.45f, 0.85f);
        } else {
            return false;
        }

        if (disposedCount > 0) {
            stack.shrink(disposedCount);
            if (stack.isEmpty()) inv.setItem(slot, ItemStack.EMPTY);
            decrementPendingDelivery(mob, itemId, disposedCount);
            itemsDisposed.addAndGet(disposedCount);
            st.lastAction = "disposed:" + itemId + "x" + disposedCount + "@" + dispPos.toShortString();
            if (!hasPendingDeliveries(mob)) {
                finishOrAbortCollection(mob.getUUID(), st, st.lastAction, now, true);
            }
            return true;
        }
        return false;
    }

    private boolean deliverToStorage(ServerLevel level,
                                     Mob mob,
                                     SimpleContainer inv,
                                     int slot,
                                     String itemId,
                                     int pendingQty,
                                     ItemClassificationEngine.ClassificationResult cls,
                                     SettlementSurvivalCoordinator.SettlementCache cache,
                                     VillagerNavigationController nav,
                                     CompatHub compatHub,
                                     LogisticsState st,
                                     long now) {
        ItemStack stack = inv.getItem(slot);
        if (stack.isEmpty()) return false;

        List<StorageRoutingScorer.StorageCandidate> candidates = buildStorageCandidates(
                level, mob, stack, cls.category(), cache, nav, compatHub, now);
        if (candidates.isEmpty()) {
            st.lastAction = "deferred_no_candidates:" + itemId;
            return false;
        }

        String prof = ActivitiesConfig.COMMON.enableProfessionPriorities.get()
                ? McaCompat.getProfessionId(mob) : "";
        List<StorageRoutingScorer.ScoredCandidate> ranked = StorageRoutingScorer.rankContainers(
                cls, itemId, prof,
                ActivitiesConfig.COMMON.preferExistingItemContainers.get(),
                ItemClassifierBridge.parseStorageOverrides(),
                candidates);
        if (ranked.isEmpty()) {
            st.lastAction = "deferred_no_ranked:" + itemId;
            return false;
        }

        int probes = 0;
        BlockPos chestPos = null;
        for (StorageRoutingScorer.ScoredCandidate sc : ranked) {
            BlockPos candPos = BlockPos.of(sc.candidate().packedPos());
            if (mob.blockPosition().distSqr(candPos) <= 9.0
                    && SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), candPos, compatHub)) {
                chestPos = candPos;
                break;
            }
            if (probes >= MAX_ACCESSIBILITY_PROBES) break;
            probes++;
            Optional<BlockPos> standOpt = findAdjacentStandingTile(level, mob, candPos, compatHub);
            if (standOpt.isEmpty()) {
                nav.markTargetUnreachable(level, mob, candPos, now, 300);
                continue;
            }
            if (!nav.isDestinationAccessible(level, mob, standOpt.get(), compatHub)) {
                nav.markTargetUnreachable(level, mob, candPos, now, 300);
                continue;
            }
            if (nav.navigateIfNeeded(level, mob, candPos, standOpt.get(), "logistics_chest",
                    "logistics_chest:" + candPos.asLong(), SHARED_LOGISTICS_CONTAINER_CAPACITY, 0.58, 2, now, 160L)) {
                TownsteadDeepBridge.tryClaimPosInTownstead(level, mob.getUUID(), "logistics", candPos, 160L);
                st.targetPos = candPos.immutable();
                st.lastAction = "walking_storage:" + cls.category().name().toLowerCase(Locale.ROOT);
                return true;
            }
        }
        if (chestPos == null) {
            st.lastAction = "deferred_no_accessible:" + itemId + "(cands=" + ranked.size() + ")";
            return false;
        }

        if (!LockAndAccessGuard.mayAccessStorage(level, mob, chestPos, false, compatHub)) {
            return false;
        }
        BlockEntity be = level.getBlockEntity(chestPos);
        if (be == null || be.isRemoved()) return false;

        int move = Math.min(pendingQty, stack.getCount());
        ItemStack toInsert = stack.copyWithCount(move);
        ItemStack leftover = insertIntoBlockEntity(be, toInsert);
        int inserted = move - leftover.getCount();
        if (inserted <= 0) {
            return false;
        }

        stack.shrink(inserted);
        if (stack.isEmpty()) inv.setItem(slot, ItemStack.EMPTY);
        decrementPendingDelivery(mob, itemId, inserted);
        itemsStored.addAndGet(inserted);

        mob.getLookControl().setLookAt(chestPos.getX() + 0.5, chestPos.getY() + 0.5, chestPos.getZ() + 0.5);
        mob.swing(InteractionHand.MAIN_HAND);
        BlockState chestState = level.getBlockState(chestPos);
        level.playSound(null, chestPos,
                chestState.is(Blocks.BARREL) ? SoundEvents.BARREL_CLOSE : SoundEvents.CHEST_CLOSE,
                SoundSource.BLOCKS, 0.35f, 1.05f);

        TownsteadDeepBridge.invalidateVillageStorageAt(level, chestPos);
        cache.dirty = true;
        st.fullStorageBackoffUntilTick = Long.MIN_VALUE;
        st.lastAction = "stored:" + itemId + "x" + inserted + "->" + cls.category() + "@" + chestPos.toShortString();

        if (!hasPendingDeliveries(mob)) {
            mob.getNavigation().stop();
            finishOrAbortCollection(mob.getUUID(), st, st.lastAction, now, true);
        }
        return true;
    }

    private Optional<CandidateDrop> scanForBestDrop(ServerLevel level,
                                                    Mob mob,
                                                    SimpleContainer inv,
                                                    SettlementSurvivalCoordinator.SettlementCache cache,
                                                    VillagerNavigationController nav,
                                                    CompatHub compatHub,
                                                    List<SortingRuleSpec> rules,
                                                    long now) {
        int hRadius = ActivitiesConfig.COMMON.collectionRadius.get();
        int vRadius = ActivitiesConfig.COMMON.verticalCollectionRadius.get();
        int maxEval = ActivitiesConfig.COMMON.maxItemsEvaluatedPerScan.get();
        int margin = ActivitiesConfig.COMMON.settlementBoundaryMargin.get();
        boolean useProf = ActivitiesConfig.COMMON.enableProfessionPriorities.get();
        String prof = useProf ? McaCompat.getProfessionId(mob) : "";
        List<String> priorityOrder = new ArrayList<>();
        for (String s : ActivitiesConfig.COMMON.sortingPriorityOrder.get()) priorityOrder.add(s);

        AABB searchBox = new AABB(mob.blockPosition()).inflate(hRadius, vRadius, hRadius);
        List<ItemEntity> nearby = level.getEntitiesOfClass(ItemEntity.class, searchBox,
                e -> e.isAlive() && !e.isRemoved() && !e.getItem().isEmpty());
        if (nearby.isEmpty()) return Optional.empty();

        nearby.sort(Comparator.comparingDouble(e -> e.distanceToSqr(mob)));
        DropEligibilityPolicy.Config eligCfg = DropOriginTracker.currentConfig();

        List<CandidateDrop> eligible = new ArrayList<>();
        int evaluated = 0;
        for (ItemEntity drop : nearby) {
            if (evaluated >= maxEval) break;
            evaluated++;

            ItemStack stack = drop.getItem();
            boolean inside = cache.isWithinSettlementBounds(drop.blockPosition(), margin);
            boolean reserved = reservations.isReservedByOther(drop.getUUID(), mob.getUUID(), now);
            boolean unreachable = nav.isTargetTemporarilyUnreachable(level, mob, drop.blockPosition(), now);
            boolean hasSpace = canAcceptAny(inv, stack);
            boolean ignored = classifier.isConfigBlacklistedOrIgnored(stack, rules);

            DropEligibilityPolicy.DropContext dCtx = DropOriginTracker.buildContext(
                    level, drop, inside, reserved, unreachable, hasSpace, ignored);
            DropEligibilityPolicy.Verdict verdict = DropEligibilityPolicy.evaluate(dCtx, mob.getUUID(), now, eligCfg);
            if (verdict != DropEligibilityPolicy.Verdict.ELIGIBLE) {
                continue;
            }

            ItemClassificationEngine.ClassificationResult cls = classifier.classify(level, stack, cache, rules);
            if (cls.disposition() == ItemDisposition.IGNORE) {
                continue;
            }
            // Don't pick up explicit waste if no disposal receptacle exists (leave it alone unless storage desired)
            if (cls.category() == ItemCategory.EXPLICIT_WASTE && cls.disposition() != ItemDisposition.DISPOSE
                    && cls.disposition() != ItemDisposition.COMPOST) {
                continue;
            }
            // Pre-verify at least one valid accessible destination exists so we never vacuum drops when storage is full!
            if (!hasAnyViableDestination(level, mob, stack, cls, cache, nav, compatHub, now)) {
                continue;
            }

            double dist = Math.sqrt(mob.distanceToSqr(drop));
            double catWeight = ItemClassificationEngine.priorityWeight(cls.category(), priorityOrder);
            double profBonus = useProf
                    ? StorageRoutingScorer.professionCollectionBonus(prof, cls.category(), cls.preferredProfessions())
                    : 0.0;
            double score = catWeight + profBonus - dist * 2.5;
            eligible.add(new CandidateDrop(drop, cls, score));
        }

        if (eligible.isEmpty()) return Optional.empty();
        eligible.sort(Comparator.comparingDouble(CandidateDrop::score).reversed());

        int probes = 0;
        for (CandidateDrop cd : eligible) {
            BlockPos pos = cd.entity().blockPosition();
            if (mob.distanceToSqr(cd.entity()) <= 5.25
                    && SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), pos, compatHub)) {
                return Optional.of(cd);
            }
            if (probes >= MAX_ACCESSIBILITY_PROBES) break;
            probes++;
            BlockPos probeTarget = SafePositionValidator.isSafeStandingPos(level, mob, pos, compatHub)
                    ? pos
                    : findAdjacentStandingTile(level, mob, pos, compatHub).orElse(pos);
            if (nav.isDestinationAccessible(level, mob, probeTarget, compatHub)) {
                return Optional.of(cd);
            }
            nav.markTargetUnreachable(level, mob, pos, now, 300);
        }
        return Optional.empty();
    }

    private boolean hasAnyViableDestination(ServerLevel level,
                                            Mob mob,
                                            ItemStack stack,
                                            ItemClassificationEngine.ClassificationResult cls,
                                            SettlementSurvivalCoordinator.SettlementCache cache,
                                            VillagerNavigationController nav,
                                            CompatHub compatHub,
                                            long now) {
        if (cls.disposition() == ItemDisposition.COMPOST && !cache.composters.isEmpty()) {
            for (BlockPos pos : cache.composters) {
                if (!level.isLoaded(pos)) continue;
                BlockState st = level.getBlockState(pos);
                if (st.getBlock() instanceof ComposterBlock
                        && st.getValue(ComposterBlock.LEVEL) != ComposterBlock.MAX_LEVEL
                        && !LockAndAccessGuard.isBlockLocked(level, pos, compatHub)
                        && TownsteadDeepBridge.mayAccess(level, mob, pos)
                        && !nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) {
                    return true;
                }
            }
        }
        if (cls.disposition() == ItemDisposition.DISPOSE && !cache.disposalReceptacles.isEmpty()) {
            for (BlockPos pos : cache.disposalReceptacles) {
                if (!level.isLoaded(pos)) continue;
                if (LockAndAccessGuard.isBlockLocked(level, pos, compatHub)) continue;
                if (!TownsteadDeepBridge.mayAccess(level, mob, pos)) continue;
                if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
                BlockEntity be = level.getBlockEntity(pos);
                if (be == null || !SettlementSurvivalCoordinator.isInspectableStorage(be)
                        || containerCanAcceptAny(be, stack)) {
                    return true;
                }
            }
            return false;
        }
        for (BlockPos pos : cache.communalContainers) {
            if (!level.isLoaded(pos)) continue;
            if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, false, compatHub)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            BlockEntity be = level.getBlockEntity(pos);
            if (be != null && containerCanAcceptAny(be, stack)) {
                return true;
            }
        }
        return false;
    }

    private List<StorageRoutingScorer.StorageCandidate> buildStorageCandidates(ServerLevel level,
                                                                               Mob mob,
                                                                               ItemStack stack,
                                                                               ItemCategory category,
                                                                               SettlementSurvivalCoordinator.SettlementCache cache,
                                                                               VillagerNavigationController nav,
                                                                               CompatHub compatHub,
                                                                               long now) {
        List<StorageRoutingScorer.StorageCandidate> out = new ArrayList<>();
        BlockPos mobPos = mob.blockPosition();
        for (BlockPos pos : cache.communalContainers) {
            if (!level.isLoaded(pos)) continue;
            if (!LockAndAccessGuard.mayAccessStorage(level, mob, pos, false, compatHub)) continue;
            if (nav.isTargetTemporarilyUnreachable(level, mob, pos, now)) continue;
            int others = nav.crowdCoordinator().countOtherClaimants("logistics_chest:" + pos.asLong(), mob.getUUID(), now);
            if (others >= SHARED_LOGISTICS_CONTAINER_CAPACITY) continue;

            BlockEntity be = level.getBlockEntity(pos);
            if (be == null || be.isRemoved()) continue;
            ContainerScan scan = inspectContainerForItem(level, be, stack, category, cache);
            if (!scan.hasFreeSpace) continue;

            SettlementSurvivalCoordinator.StorageMetadata meta = cache.storageMeta.getOrDefault(
                    pos, SettlementSurvivalCoordinator.StorageMetadata.EMPTY);
            boolean tsClaimed = TownsteadDeepBridge.isClaimedByOtherInTownstead(level, mob.getUUID(), "logistics", pos);

            out.add(new StorageRoutingScorer.StorageCandidate(
                    pos.asLong(),
                    pos.distSqr(mobPos),
                    true,
                    scan.containsSameItem,
                    scan.containsSameCategory,
                    scan.isEmpty,
                    meta.buildingType(),
                    meta.buildingFamily(),
                    meta.buildingStorageRoles(),
                    meta.blockStorageRoles(),
                    meta.blockCategoryHints(),
                    meta.nearbyWorkstations(),
                    others,
                    tsClaimed
            ));
        }
        return out;
    }

    private record ContainerScan(boolean hasFreeSpace, boolean containsSameItem, boolean containsSameCategory, boolean isEmpty) {}

    private ContainerScan inspectContainerForItem(ServerLevel level,
                                                  BlockEntity be,
                                                  ItemStack targetStack,
                                                  ItemCategory targetCategory,
                                                  SettlementSurvivalCoordinator.SettlementCache cache) {
        boolean hasSpace = false;
        boolean sameItem = false;
        boolean sameCat = false;
        boolean allEmpty = true;

        if (be instanceof Container c) {
            int size = c.getContainerSize();
            for (int i = 0; i < size; i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty()) {
                    if (c.canPlaceItem(i, targetStack)) hasSpace = true;
                } else {
                    allEmpty = false;
                    if (ItemStack.isSameItemSameTags(s, targetStack)) {
                        sameItem = true;
                        if (s.getCount() < Math.min(s.getMaxStackSize(), c.getMaxStackSize())
                                && c.canPlaceItem(i, targetStack)) {
                            hasSpace = true;
                        }
                    } else if (!sameCat && quickCategoryMatch(level, s, targetCategory, cache)) {
                        sameCat = true;
                    }
                }
            }
            return new ContainerScan(hasSpace, sameItem, sameCat, allEmpty);
        }

        Optional<IItemHandler> hOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (hOpt.isPresent()) {
            IItemHandler h = hOpt.get();
            ItemStack probe = targetStack.copyWithCount(1);
            for (int i = 0; i < h.getSlots(); i++) {
                ItemStack s = h.getStackInSlot(i);
                if (!s.isEmpty()) {
                    allEmpty = false;
                    if (ItemStack.isSameItemSameTags(s, targetStack)) {
                        sameItem = true;
                    } else if (!sameCat && quickCategoryMatch(level, s, targetCategory, cache)) {
                        sameCat = true;
                    }
                }
                if (!hasSpace && h.insertItem(i, probe, true).isEmpty()) {
                    hasSpace = true;
                }
            }
        }
        return new ContainerScan(hasSpace, sameItem, sameCat, allEmpty);
    }

    private boolean quickCategoryMatch(ServerLevel level,
                                       ItemStack existing,
                                       ItemCategory targetCategory,
                                       SettlementSurvivalCoordinator.SettlementCache cache) {
        return classifier.classify(level, existing, cache, sortingRulesSupplier.get()).category() == targetCategory;
    }

    private static boolean containerCanAcceptAny(BlockEntity be, ItemStack stack) {
        if (be == null || stack == null || stack.isEmpty()) return false;
        if (be instanceof Container c) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                if (!c.canPlaceItem(i, stack)) continue;
                ItemStack s = c.getItem(i);
                if (s.isEmpty()) return true;
                if (ItemStack.isSameItemSameTags(s, stack)
                        && s.getCount() < Math.min(s.getMaxStackSize(), c.getMaxStackSize())) {
                    return true;
                }
            }
            return false;
        }
        Optional<IItemHandler> hOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (hOpt.isPresent()) {
            IItemHandler h = hOpt.get();
            ItemStack probe = stack.copyWithCount(1);
            for (int i = 0; i < h.getSlots(); i++) {
                if (h.insertItem(i, probe, true).isEmpty()) return true;
            }
        }
        return false;
    }

    private static ItemStack insertIntoBlockEntity(BlockEntity be, ItemStack stack) {
        if (be instanceof Container container) {
            ItemStack rem = stack.copy();
            int maxSlot = container.getMaxStackSize();
            // First merge with existing matching stacks
            for (int i = 0; i < container.getContainerSize() && !rem.isEmpty(); i++) {
                if (!container.canPlaceItem(i, rem)) continue;
                ItemStack slot = container.getItem(i);
                if (!slot.isEmpty() && ItemStack.isSameItemSameTags(slot, rem)) {
                    int cap = Math.min(slot.getMaxStackSize(), maxSlot);
                    if (slot.getCount() < cap) {
                        int add = Math.min(rem.getCount(), cap - slot.getCount());
                        slot.grow(add);
                        rem.shrink(add);
                    }
                }
            }
            // Then fill empty slots
            for (int i = 0; i < container.getContainerSize() && !rem.isEmpty(); i++) {
                if (!container.canPlaceItem(i, rem)) continue;
                if (container.getItem(i).isEmpty()) {
                    int put = Math.min(rem.getCount(), Math.min(rem.getMaxStackSize(), maxSlot));
                    container.setItem(i, rem.copyWithCount(put));
                    rem.shrink(put);
                }
            }
            container.setChanged();
            return rem;
        }
        Optional<IItemHandler> handlerOpt = be.getCapability(ForgeCapabilities.ITEM_HANDLER).resolve();
        if (handlerOpt.isPresent()) {
            IItemHandler h = handlerOpt.get();
            ItemStack rem = stack.copy();
            for (int i = 0; i < h.getSlots() && !rem.isEmpty(); i++) {
                rem = h.insertItem(i, rem, false);
            }
            return rem;
        }
        return stack;
    }

    public static boolean canAcceptAny(SimpleContainer inv, ItemStack stack) {
        if (inv == null || stack == null || stack.isEmpty()) return false;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) return true;
            if (ItemStack.isSameItemSameTags(s, stack) && s.getCount() < s.getMaxStackSize()) {
                return true;
            }
        }
        return false;
    }

    private Optional<BlockPos> pickFirstAccessiblePos(ServerLevel level, Mob mob, List<BlockPos> ordered,
                                                      VillagerNavigationController nav, CompatHub compatHub, long now) {
        int probes = 0;
        for (BlockPos target : ordered) {
            if (mob.blockPosition().distSqr(target) <= 9.0
                    && SafePositionValidator.hasUnobstructedReach(level, mob.blockPosition(), target, compatHub)) {
                return Optional.of(target);
            }
            if (probes >= MAX_ACCESSIBILITY_PROBES) break;
            probes++;
            Optional<BlockPos> standOpt = findAdjacentStandingTile(level, mob, target, compatHub);
            if (standOpt.isEmpty()) {
                nav.markTargetUnreachable(level, mob, target, now, 300);
                continue;
            }
            if (nav.isDestinationAccessible(level, mob, standOpt.get(), compatHub)) {
                return Optional.of(target);
            }
            nav.markTargetUnreachable(level, mob, target, now, 300);
        }
        return Optional.empty();
    }

    private static Optional<BlockPos> findAdjacentStandingTile(ServerLevel level, Mob mob, BlockPos target,
                                                               CompatHub compatHub) {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}};
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int[] d : dirs) {
            boolean diag = d[0] != 0 && d[1] != 0;
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos cand = target.offset(d[0], dy, d[1]);
                if (!SafePositionValidator.isSafeStandingPos(level, mob, cand, compatHub)) continue;
                if (!SafePositionValidator.hasUnobstructedReach(level, cand, target, compatHub)) continue;
                double dist = cand.distSqr(mob.blockPosition()) + (diag ? 1.5 : 0.0);
                if (dist < bestDist) {
                    bestDist = dist;
                    best = cand;
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private void finishOrAbortCollection(UUID mobId, LogisticsState st, String reason, long now, boolean completed) {
        reservations.releaseVillager(mobId);
        st.phase = Phase.IDLE;
        st.targetDropId = null;
        st.targetPos = null;
        st.lastAction = reason;
        if (completed) {
            st.cooldownUntilTick = now + ActivitiesConfig.COMMON.postTaskCooldownTicks.get();
        }
    }

    // --- Persisted pending delivery ledger on villager entity NBT ---

    public static void addPendingDelivery(Mob mob, String itemId, int count) {
        if (mob == null || itemId == null || itemId.isEmpty() || count <= 0) return;
        CompoundTag root = mob.getPersistentData();
        CompoundTag map = root.getCompound(NBT_PENDING_DELIVERIES);
        map.putInt(itemId, map.getInt(itemId) + count);
        root.put(NBT_PENDING_DELIVERIES, map);
    }

    public static int getPendingDeliveryCount(Mob mob, String itemId) {
        if (mob == null || itemId == null) return 0;
        CompoundTag root = mob.getPersistentData();
        if (!root.contains(NBT_PENDING_DELIVERIES)) return 0;
        return Math.max(0, root.getCompound(NBT_PENDING_DELIVERIES).getInt(itemId));
    }

    private static void decrementPendingDelivery(Mob mob, String itemId, int amount) {
        if (mob == null || itemId == null || amount <= 0) return;
        CompoundTag root = mob.getPersistentData();
        if (!root.contains(NBT_PENDING_DELIVERIES)) return;
        CompoundTag map = root.getCompound(NBT_PENDING_DELIVERIES);
        int next = map.getInt(itemId) - amount;
        if (next <= 0) map.remove(itemId);
        else map.putInt(itemId, next);
        if (map.isEmpty()) root.remove(NBT_PENDING_DELIVERIES);
        else root.put(NBT_PENDING_DELIVERIES, map);
    }

    private static void removePendingDelivery(Mob mob, String itemId) {
        if (mob == null || itemId == null) return;
        CompoundTag root = mob.getPersistentData();
        if (!root.contains(NBT_PENDING_DELIVERIES)) return;
        CompoundTag map = root.getCompound(NBT_PENDING_DELIVERIES);
        map.remove(itemId);
        if (map.isEmpty()) root.remove(NBT_PENDING_DELIVERIES);
        else root.put(NBT_PENDING_DELIVERIES, map);
    }

    private static void clearAllPendingDeliveries(Mob mob) {
        if (mob != null) mob.getPersistentData().remove(NBT_PENDING_DELIVERIES);
    }

    public static boolean hasPendingDeliveries(Mob mob) {
        if (mob == null) return false;
        CompoundTag root = mob.getPersistentData();
        return root.contains(NBT_PENDING_DELIVERIES) && !root.getCompound(NBT_PENDING_DELIVERIES).isEmpty();
    }

    private static void reconcilePendingDeliveries(Mob mob, SimpleContainer inv) {
        CompoundTag root = mob.getPersistentData();
        if (!root.contains(NBT_PENDING_DELIVERIES)) return;
        CompoundTag map = root.getCompound(NBT_PENDING_DELIVERIES);
        if (map.isEmpty()) {
            root.remove(NBT_PENDING_DELIVERIES);
            return;
        }
        Map<String, Integer> actual = new HashMap<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty()) {
                actual.merge(itemIdOf(s), s.getCount(), Integer::sum);
            }
        }
        List<String> keys = new ArrayList<>(map.getAllKeys());
        for (String key : keys) {
            int have = actual.getOrDefault(key, 0);
            int owed = map.getInt(key);
            if (have <= 0 || owed <= 0) {
                map.remove(key);
            } else if (owed > have) {
                map.putInt(key, have);
            }
        }
        if (map.isEmpty()) root.remove(NBT_PENDING_DELIVERIES);
        else root.put(NBT_PENDING_DELIVERIES, map);
    }

    private int findHighestPriorityPendingSlot(ServerLevel level,
                                               Mob mob,
                                               SimpleContainer inv,
                                               SettlementSurvivalCoordinator.SettlementCache cache,
                                               List<SortingRuleSpec> rules) {
        CompoundTag root = mob.getPersistentData();
        if (!root.contains(NBT_PENDING_DELIVERIES)) return -1;
        CompoundTag map = root.getCompound(NBT_PENDING_DELIVERIES);
        List<String> order = new ArrayList<>();
        for (String s : ActivitiesConfig.COMMON.sortingPriorityOrder.get()) order.add(s);

        int bestSlot = -1;
        int bestPriority = Integer.MIN_VALUE;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (s.isEmpty()) continue;
            String id = itemIdOf(s);
            if (map.getInt(id) <= 0) continue;
            ItemClassificationEngine.ClassificationResult cls = classifier.classify(level, s, cache, rules);
            int prio = ItemClassificationEngine.priorityWeight(cls.category(), order);
            if (prio > bestPriority) {
                bestPriority = prio;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    private static String itemIdOf(ItemStack stack) {
        ResourceLocation rl = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return rl == null ? "minecraft:air" : rl.toString().toLowerCase(Locale.ROOT);
    }

    public String statusSummary() {
        return String.format(
                "Item Logistics [enabled=%s activeCollectors=%d reservedDrops=%d] | collected=%d stored=%d composted=%d disposed=%d yieldedToPlayers=%d fullStorageDeferrals=%d",
                ActivitiesConfig.COMMON.enableItemLogistics.get(),
                reservations.activeCollectorCount(),
                reservations.activeItemReservationCount(),
                itemsCollected.get(),
                itemsStored.get(),
                itemsComposted.get(),
                itemsDisposed.get(),
                yieldedToPlayers.get(),
                fullStorageDeferrals.get()
        );
    }
}
