package dev.otectus.mcaactivities;

import dev.otectus.mcaactivities.command.ActivitiesCommand;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftInteractionHandler;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.bus.api.SubscribeEvent;

/**
 * Forge event-bus subscriber wiring world lifecycle, interactions, safety interruptions, and commands.
 */
public final class ActivitiesForgeEvents {
    private final ActivitiesRuntime runtime;

    public ActivitiesForgeEvents(ActivitiesRuntime runtime) {
        this.runtime = runtime;
    }

    @SubscribeEvent
    public void onServerAboutToStart(ServerAboutToStartEvent event) {
        runtime.onServerStarting(event.getServer());
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        runtime.onServerStarted(event.getServer());
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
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

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getTarget() instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)) {
            return;
        }

        // Preserve normal right-click MCA interaction! Shift+Right-Click initiates activity UI or food offering.
        if (!player.isShiftKeyDown()) {
            return;
        }

        if (!player.getMainHandItem().isEmpty() && player.getMainHandItem().has(net.minecraft.core.component.DataComponents.FOOD)) {
            if (runtime.activityManager().offerMealFood(player)) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
        }

        runtime.activityManager().openSelectionScreenForNpc(player, npc);
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getLevel().isClientSide || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (event.getEntity() instanceof ServerPlayer sp && sp.isShiftKeyDown()) {
            InteractionResult res = TableTopCraftInteractionHandler.tryHandleShiftClickBoard(
                    sp, event.getPos(), runtime.ttcBridge(), runtime.tabletopGames());
            if (res.consumesAction()) {
                event.setCanceled(true);
                event.setCancellationResult(res);
            }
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
        runtime.activityManager().getActivityForEntity(sl.getServer(), le.getUUID()).ifPresent(act ->
                runtime.activityManager().withdrawParticipant(sl.getServer(), act.getInstanceId(), le.getUUID(), "attacked"));
    }

    @SubscribeEvent
    public void onLivingDeath(LivingDeathEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel sl)) return;
        LivingEntity le = event.getEntity();
        runtime.npcController().releaseNpc(sl, le.getUUID());
        runtime.activityManager().getActivityForEntity(sl.getServer(), le.getUUID()).ifPresent(act ->
                runtime.activityManager().withdrawParticipant(sl.getServer(), act.getInstanceId(), le.getUUID(), "participant_died"));
    }

    @SubscribeEvent
    public void onBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel sl)) return;
        BlockPos pos = event.getPos();
        if (event.getState().is(ModBlocks.ACTIVITY_MARKER.get())) {
            ActivitiesSavedData data = ActivitiesSavedData.get(sl.getServer());
            data.markers().remove(ActivitiesRuntime.markerKey(sl, pos));
            data.setDirty();
            runtime.locations().invalidateCache();
        }
        if (runtime.ttcBridge().detectBoardGame(sl, pos).isPresent()) {
            runtime.tabletopGames().onBoardBrokenOrRemoved(sl, pos, null);
        }
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            runtime.activityManager().leaveOrWithdrawPlayer(sp, "disconnected");
        }
    }

    @SubscribeEvent
    public void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer sp) {
            runtime.activityManager().leaveOrWithdrawPlayer(sp, "changed_dimension");
        }
    }
}
