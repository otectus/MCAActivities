package dev.otectus.mcaactivities.client;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.hud.ActivityHudOverlay;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBoardBridge;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftGeometry;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket;
import dev.otectus.mcaactivities.network.packets.C2SChessActionPacket;
import dev.otectus.mcaactivities.network.packets.C2STtcGameActionPacket;
import dev.otectus.mcaactivities.network.packets.S2CBoardReservationSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenChessScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenTtcGameScreenPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.Optional;
import java.util.UUID;

/**
 * Game-bus client tick, world-first reserved board click interception, and HUD overlay listeners.
 */
@EventBusSubscriber(modid = McaActivitiesMod.MOD_ID, value = Dist.CLIENT)
public final class ClientForgeEvents {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private ClientForgeEvents() {}

    @SubscribeEvent
    public static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientPacketHandler.clearSessionState();
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onClientRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || !event.getLevel().isClientSide()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        String dim = mc.level.dimension().location().toString();
        BlockPos pos = event.getPos();
        Optional<S2CBoardReservationSyncPacket.SpotDto> spotOpt = ClientPacketHandler.reservedSpot(dim, pos);
        if (spotOpt.isEmpty()) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }

        S2CBoardReservationSyncPacket.SpotDto spot = spotOpt.get();
        if (spot.isClock()) {
            ActivitiesNetwork.sendToServer(C2SActivityControlPacket.forBoardPos(
                    C2SActivityControlPacket.Action.INSPECT_CLOCK, pos));
            return;
        }
        if (!spot.isParticipant()) {
            ActivitiesNetwork.sendToServer(C2SActivityControlPacket.forBoardPos(
                    C2SActivityControlPacket.Action.SPECTATE_BOARD, pos));
            return;
        }

        Direction facing = TableTopCraftBoardBridge.extractHorizontalFacing(mc.level.getBlockState(pos));
        Direction hitFace = event.getFace();
        var hitVec = event.getHitVec().getLocation();

        if (TabletopGameId.CHESS.equals(spot.gameId())) {
            int sq = TableTopCraftGeometry.chessSquareFromHit(pos, facing, hitFace, hitVec);
            if (sq >= 0) {
                S2COpenChessScreenPacket cached = ClientPacketHandler.lastChessState();
                long rev = (cached != null && cached.matchId().equals(spot.matchId())) ? cached.revision() : 0L;
                ActivitiesNetwork.sendToServer(new C2SChessActionPacket(
                        spot.matchId(), C2SChessActionPacket.Action.SELECT_SQUARE, sq, -1, '\0', rev));
            }
        } else if (TabletopGameId.CONNECT_FOUR.equals(spot.gameId())) {
            int col = TableTopCraftGeometry.connectFourColumnFromHit(pos, facing, hitFace, hitVec);
            if (col >= 0) {
                S2COpenTtcGameScreenPacket cached = ClientPacketHandler.lastTtcState();
                long rev = (cached != null && cached.matchId().equals(spot.matchId())) ? cached.revision() : 0L;
                ActivitiesNetwork.sendToServer(new C2STtcGameActionPacket(
                        spot.matchId(), "connect_four", C2STtcGameActionPacket.Action.PLAY, col, rev));
            }
        } else if (TabletopGameId.TIC_TAC_TOE.equals(spot.gameId())) {
            int cell = TableTopCraftGeometry.ticTacToeCellFromHit(pos, hitFace, hitVec);
            if (cell >= 0) {
                S2COpenTtcGameScreenPacket cached = ClientPacketHandler.lastTtcState();
                long rev = (cached != null && cached.matchId().equals(spot.matchId())) ? cached.revision() : 0L;
                ActivitiesNetwork.sendToServer(new C2STtcGameActionPacket(
                        spot.matchId(), "tic_tac_toe", C2STtcGameActionPacket.Action.PLAY, cell, rev));
            }
        }
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            return;
        }
        while (Keybinds.OPEN_JOURNAL.consumeClick()) {
            if (!ActivitiesPresentationHooks.tryInterceptJournalOpen()) {
                ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                        C2SActivityControlPacket.Action.REQUEST_JOURNAL, ZERO_UUID));
            }
        }
        while (Keybinds.OPEN_BOARD_VIEW.consumeClick()) {
            UUID activeId = ClientPacketHandler.activeMatchIdForWorldPrompt().orElse(ZERO_UUID);
            ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                    C2SActivityControlPacket.Action.OPEN_ACTIVE_BOARD_SCREEN, activeId));
        }
        while (Keybinds.QUICK_INVITE.consumeClick()) {
            if (mc.hitResult instanceof EntityHitResult ehr) {
                ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                        C2SActivityControlPacket.Action.OPEN_SELECTION_FOR_NPC, ehr.getEntity().getUUID()));
            } else if (mc.hitResult instanceof BlockHitResult bhr && bhr.getType() == HitResult.Type.BLOCK
                    && mc.level != null && isLookingAtTabletopBoard(mc, bhr.getBlockPos())) {
                ActivitiesNetwork.sendToServer(C2SActivityControlPacket.forBoardPos(
                        C2SActivityControlPacket.Action.OPEN_BOARD_CHALLENGE, bhr.getBlockPos()));
            } else if (hasFinishedRematchCandidate()) {
                UUID matchId = ClientPacketHandler.activeMatchIdForWorldPrompt().orElse(ZERO_UUID);
                ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                        C2SActivityControlPacket.Action.QUICK_REMATCH, matchId));
            } else {
                ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                        C2SActivityControlPacket.Action.JOIN_NEAREST, ZERO_UUID));
            }
        }
    }

    private static boolean isLookingAtTabletopBoard(Minecraft mc, BlockPos pos) {
        var key = BuiltInRegistries.BLOCK.getKey(mc.level.getBlockState(pos).getBlock());
        if (key == null) return false;
        if ("table_top_craft".equals(key.getNamespace())) {
            String p = key.getPath();
            return p.contains("chess") && !p.contains("piece_figure") && !p.contains("timer")
                    || p.contains("connect_four")
                    || p.contains("tic_tac_toe");
        }
        return "mcaactivities".equals(key.getNamespace())
                && ("chessboard".equals(key.getPath()) || "game_table".equals(key.getPath()));
    }

    private static boolean hasFinishedRematchCandidate() {
        S2COpenChessScreenPacket c = ClientPacketHandler.lastChessState();
        if (c != null && !"ACTIVE".equals(c.status())) return true;
        S2COpenTtcGameScreenPacket t = ClientPacketHandler.lastTtcState();
        return t != null && !"ACTIVE".equals(t.status());
    }

    @SubscribeEvent
    public static void onRenderGuiOverlay(RenderGuiLayerEvent.Post event) {
        if (event.getName().equals(VanillaGuiLayers.HOTBAR)) {
            ActivityHudOverlay.render(event.getGuiGraphics());
        }
    }
}
