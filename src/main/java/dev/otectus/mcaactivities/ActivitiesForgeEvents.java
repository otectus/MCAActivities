package dev.otectus.mcaactivities;

import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.ai.TemporaryPropHandle;
import dev.otectus.mcaactivities.ai.overhaul.DropOriginTracker;
import dev.otectus.mcaactivities.command.ActivitiesCommand;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftInteractionHandler;
import dev.otectus.mcaactivities.game.BoardReservationService;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.registry.ModBlocks;
import dev.otectus.mcaactivities.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.piston.PistonStructureResolver;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * NeoForge game-bus subscriber wiring world lifecycle, dual-event Shift+Right-Click handling with
 * 1-tick dedup (XM-002, XM-006), safety interruptions, prop recovery (XM-003, MA-007), physical board
 * protection/removal hooks, chunk unload pauses, and commands.
 */
public final class ActivitiesForgeEvents {
    private static final long CLICK_DEDUP_WINDOW_TICKS = 1L;

    record ClickDecision(UUID targetId, InteractionHand hand, long tick, InteractionResult consumedResult) {
        boolean consumed() { return consumedResult != null; }
    }

    private final ActivitiesRuntime runtime;
    private final Map<UUID, ClickDecision> recentPreciseClicks = new ConcurrentHashMap<>();

    public ActivitiesForgeEvents(ActivitiesRuntime runtime) {
        this.runtime = runtime;
    }

    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent event) {
        recentPreciseClicks.clear();
        runtime.onServerStarting(event.getServer());
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        runtime.onServerStarted(event.getServer());
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        recentPreciseClicks.clear();
        runtime.onServerStopping(event.getServer());
    }

    @SubscribeEvent
    public void onServerTick(ServerTickEvent.Post event) {
        runtime.tick(event.getServer());
    }

    @SubscribeEvent
    public void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(runtime.reloadListener());
    }

    @SubscribeEvent
    public void onRegisterCommands(RegisterCommandsEvent event) {
        ActivitiesCommand.register(event.getDispatcher(), runtime);
    }

    enum ShiftInteractAction {
        OPEN_SELECTION,
        OFFER_MEAL,
        PASS
    }

    static ShiftInteractAction classifyShiftInteract(boolean handEmpty, boolean holdingJournal,
                                                     boolean holdingEdible, boolean npcInMealActivity) {
        if (holdingEdible) {
            return npcInMealActivity ? ShiftInteractAction.OFFER_MEAL : ShiftInteractAction.PASS;
        }
        if (handEmpty || holdingJournal) {
            return ShiftInteractAction.OPEN_SELECTION;
        }
        return ShiftInteractAction.PASS;
    }

    void recordPreciseClick(UUID playerId, UUID targetId, InteractionHand hand, long tick, InteractionResult consumedResult) {
        recentPreciseClicks.put(playerId, new ClickDecision(targetId, hand, tick, consumedResult));
    }

    ClickDecision echoPreciseClick(UUID playerId, UUID targetId, InteractionHand hand, long tick) {
        ClickDecision prev = recentPreciseClicks.get(playerId);
        if (prev == null || !prev.targetId().equals(targetId) || prev.hand() != hand) {
            return null;
        }
        long elapsed = tick - prev.tick();
        if (elapsed < 0L || elapsed > CLICK_DEDUP_WINDOW_TICKS) {
            recentPreciseClicks.remove(playerId, prev);
            return null;
        }
        return prev;
    }

    void clearPreciseClick(UUID playerId) {
        recentPreciseClicks.remove(playerId);
    }

    /**
     * MCA Reborn 1.21.1 opens its interaction screen in {@code VillagerEntityMCA#interactAt},
     * which fires {@code EntityInteractSpecific} before {@code EntityInteract}. Intercept at
     * {@code EventPriority.LOW} so security/gift/detention handlers run first, and record the
     * decision in a 1-tick cache so the plain {@code EntityInteract} half never double-fires (XM-002, XM-006).
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onEntityInteractSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)) {
            return;
        }
        InteractionResult consumed = handleShiftInteract(serverLevel, player, npc);
        recordPreciseClick(player.getUUID(), npc.getUUID(), event.getHand(), serverLevel.getGameTime(), consumed);
        if (consumed != null) {
            event.setCanceled(true);
            event.setCancellationResult(consumed);
        }
    }

    /**
     * Fallback for plain {@code EntityInteract} clicks (e.g., synthetic/alternate clients).
     * Reuses the 1-tick {@code EntityInteractSpecific} decision so no click is ever handled twice (XM-002).
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.isCanceled()) {
            return;
        }
        if (event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getLevel() instanceof ServerLevel serverLevel)) {
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)) {
            return;
        }
        ClickDecision echoed = echoPreciseClick(player.getUUID(), npc.getUUID(), event.getHand(), serverLevel.getGameTime());
        if (echoed != null) {
            if (echoed.consumed()) {
                event.setCanceled(true);
                event.setCancellationResult(echoed.consumedResult());
            }
            return;
        }
        InteractionResult consumed = handleShiftInteract(serverLevel, player, npc);
        if (consumed != null) {
            event.setCanceled(true);
            event.setCancellationResult(consumed);
        }
    }

    private InteractionResult handleShiftInteract(ServerLevel serverLevel, ServerPlayer player, LivingEntity npc) {
        // Preserve normal right-click MCA interaction! Shift+Right-Click initiates activity UI or food offering.
        if (!player.isShiftKeyDown()) {
            return null;
        }
        if (!isNpcEligibleForShiftInteract(serverLevel, player, npc)) {
            return null;
        }

        ItemStack held = player.getMainHandItem();
        boolean handEmpty = held.isEmpty();
        boolean holdingJournal = !handEmpty && held.is(ModItems.ACTIVITY_JOURNAL.get());
        boolean holdingEdible = !handEmpty && held.has(DataComponents.FOOD);
        boolean npcInMealActivity = holdingEdible
                && runtime.activityManager().isEntityInMealActivity(player.server, npc.getUUID());

        ShiftInteractAction action = classifyShiftInteract(handEmpty, holdingJournal, holdingEdible, npcInMealActivity);
        if (action == ShiftInteractAction.OFFER_MEAL) {
            if (runtime.activityManager().offerMealFood(player)) {
                return InteractionResult.SUCCESS;
            }
            return null;
        }
        if (action == ShiftInteractAction.OPEN_SELECTION) {
            runtime.activityManager().openSelectionScreenForNpc(player, npc);
            return InteractionResult.SUCCESS;
        }
        return null;
    }

    private boolean isNpcEligibleForShiftInteract(ServerLevel level, ServerPlayer player, LivingEntity npc) {
        if (!npc.isAlive() || npc.isRemoved() || npc.isSleeping()) {
            return false;
        }
        if (McaCompat.isHostileMobCompatProxy(npc) || McaCompat.isPanickingOrGrieving(npc)) {
            return false;
        }
        if (npc instanceof Mob mob && mob.getTarget() != null) {
            return false;
        }
        if (runtime.compatHub().isRestrainedOrDetained(level, npc.getUUID())
                || ActivityNpcController.isPreemptedByHigherPriorityLease(npc)) {
            return false;
        }
        return runtime.compatHub().maySocialize(npc, player);
    }

    /**
     * Runs at LOW priority so protection mods may cancel first; intercepts ONLY reserved boards/clocks
     * and explicit Activity Journal clicks on idle compatible boards while preserving native free play.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getLevel().isClientSide) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer sp)) {
            return;
        }
        InteractionResult res = TableTopCraftInteractionHandler.handleRightClickBlock(
                sp,
                event.getPos(),
                event.getFace(),
                event.getHitVec().getLocation(),
                event.getHand(),
                runtime.ttcBridge(),
                runtime.tabletopGames());
        if (res.consumesAction()) {
            event.setCanceled(true);
            event.setCancellationResult(res);
        }
    }

    @SubscribeEvent
    public void onItemFished(ItemFishedEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp && !sp.level().isClientSide) {
            runtime.activityManager().onPlayerFished(sp);
        }
    }

    @SubscribeEvent
    public void onLivingHurt(LivingDamageEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        LivingEntity le = event.getEntity();
        runtime.villagerOverhaul().logistics().onVillagerInterrupted(le.getUUID());
        runtime.activityManager().getActivityForEntity(sl.getServer(), le.getUUID()).ifPresent(act ->
                runtime.activityManager().withdrawParticipant(sl.getServer(), act.getInstanceId(), le.getUUID(), "attacked"));
    }

    /** Marks items dropped by a dying player so villagers strictly protect player death loot. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDrops(LivingDropsEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer sp && sp.level() instanceof ServerLevel sl) {
            DropOriginTracker.markPlayerDeathDrops(sp, event.getDrops(), sl.getGameTime());
        }
    }

    /** Marks intentionally tossed player drops so the dedicated player-drop grace period applies. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onItemToss(ItemTossEvent event) {
        if (event.isCanceled()) return;
        if (event.getPlayer() != null && event.getEntity() != null && event.getPlayer().level() instanceof ServerLevel sl) {
            DropOriginTracker.markPlayerTossedDrop(event.getPlayer(), event.getEntity(), sl.getGameTime());
        }
    }

    /** Restores any stashed genuine mainhand item at HIGHEST priority before death loot runs (XM-003, MA-007). */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void onLivingDeathRestoreProps(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel)) return;
        LivingEntity le = event.getEntity();
        TemporaryPropHandle.restoreFromPersistentData(le);
    }

    /** Irreversible death withdrawal runs at LOWEST priority only on uncanceled deaths (XM-012). */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onLivingDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getEntity().level() instanceof ServerLevel sl)) return;
        LivingEntity le = event.getEntity();
        runtime.villagerOverhaul().onEntityRemovedOrDied(le.getUUID());
        runtime.npcController().releaseNpc(sl, le.getUUID());
        runtime.activityManager().getActivityForEntity(sl.getServer(), le.getUUID()).ifPresent(act ->
                runtime.activityManager().withdrawParticipant(sl.getServer(), act.getInstanceId(), le.getUUID(), "participant_died"));
    }

    /** Recovers stashed props and clears stale active markers after chunk unload or server crash (MA-007, XM-007). */
    @SubscribeEvent
    public void onEntityJoinLevel(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity le)) return;
        if (!runtime.activityManager().isEntityInActivity(le.getUUID())) {
            TemporaryPropHandle.restoreFromPersistentData(le);
            ActivityNpcController.setActiveMarker(le, false);
        }
    }

    /** Runs at LOWEST priority so canceled block breaks (protection mods) NEVER disrupt an active match. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel sl)) return;
        BlockPos pos = event.getPos();
        runtime.villagerOverhaul().onBlockChanged(sl, pos);
        if (event.getState().is(ModBlocks.ACTIVITY_MARKER.get())) {
            ActivitiesSavedData data = ActivitiesSavedData.get(sl.getServer());
            data.markers().remove(ActivitiesRuntime.markerKey(sl, pos));
            data.setDirty();
            runtime.locations().invalidateCache();
        }
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(sl, pos);
        if (runtime.tabletopGames().reservations().isBoardReserved(key)
                || runtime.tabletopGames().reservations().isClockReserved(key)
                || runtime.ttcBridge().detectBoardGame(sl, pos).isPresent()
                || runtime.ttcBridge().detectClock(sl, pos)) {
            runtime.tabletopGames().onBoardBrokenOrRemoved(sl, pos, null);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
        if (event.isCanceled() || !(event.getLevel() instanceof ServerLevel sl)) return;
        runtime.villagerOverhaul().onBlockChanged(sl, event.getPos());
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onExplosionDetonate(ExplosionEvent.Detonate event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        for (BlockPos pos : event.getAffectedBlocks()) {
            runtime.villagerOverhaul().onBlockChanged(sl, pos);
            BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(sl, pos);
            if (runtime.tabletopGames().reservations().isBoardReserved(key)
                    || runtime.tabletopGames().reservations().isClockReserved(key)) {
                runtime.tabletopGames().onBoardBrokenOrRemoved(sl, pos, null);
            }
        }
    }

    @SubscribeEvent
    public void onPistonPre(PistonEvent.Pre event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        if (isReservedOrClock(sl, event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        // Inspect the entire multi-block piston push/destroy chain so indirect pushes cannot break reserved boards (MA-019)
        PistonStructureResolver resolver = event.getStructureHelper();
        if (resolver == null) {
            resolver = new PistonStructureResolver(
                    sl, event.getPos(), event.getDirection(),
                    event.getPistonMoveType() == PistonEvent.PistonMoveType.EXTEND);
        }
        if (resolver.resolve()) {
            for (BlockPos pos : resolver.getToPush()) {
                if (isReservedOrClock(sl, pos)) {
                    event.setCanceled(true);
                    return;
                }
            }
            for (BlockPos pos : resolver.getToDestroy()) {
                if (isReservedOrClock(sl, pos)) {
                    event.setCanceled(true);
                    return;
                }
            }
        }
    }

    private boolean isReservedOrClock(ServerLevel sl, BlockPos pos) {
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(sl, pos);
        return runtime.tabletopGames().reservations().isBoardReserved(key)
                || runtime.tabletopGames().reservations().isClockReserved(key);
    }

    @SubscribeEvent
    public void onChunkUnload(ChunkEvent.Unload event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        var chunkPos = event.getChunk().getPos();
        runtime.tabletopGames().onChunkUnloaded(sl, chunkPos.x, chunkPos.z);
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            runtime.tabletopGames().syncReservationsToPlayer(sp);
            runtime.tabletopGames().resyncActiveMatchesToPlayer(sp);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            clearPreciseClick(sp.getUUID());
            runtime.activityManager().leaveOrWithdrawPlayer(sp, "disconnected");
            runtime.activityManager().getRateLimiter().remove(sp.getUUID());
            runtime.tabletopGames().onPlayerLoggedOut(sp.getUUID());
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            runtime.activityManager().leaveOrWithdrawPlayer(sp, "changed_dimension");
            runtime.tabletopGames().syncReservationsToPlayer(sp);
        }
    }
}
