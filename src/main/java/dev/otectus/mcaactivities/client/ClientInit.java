package dev.otectus.mcaactivities.client;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.render.ChessboardBlockEntityRenderer;
import dev.otectus.mcaactivities.client.render.SeatEntityRenderer;
import dev.otectus.mcaactivities.client.screen.ActivityJournalScreen;
import dev.otectus.mcaactivities.client.screen.ActivitySelectionScreen;
import dev.otectus.mcaactivities.client.screen.BoardChallengeScreen;
import dev.otectus.mcaactivities.client.screen.ChessScreen;
import dev.otectus.mcaactivities.client.screen.ConnectFourScreen;
import dev.otectus.mcaactivities.client.screen.DiceScreen;
import dev.otectus.mcaactivities.client.screen.TicTacToeScreen;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.network.packets.S2CActivityHudSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2CBoardReservationSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenActivitySelectionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenBoardChallengePacket;
import dev.otectus.mcaactivities.network.packets.S2COpenChessScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenDiceScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenJournalPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenTtcGameScreenPacket;
import dev.otectus.mcaactivities.registry.ModBlockEntities;
import dev.otectus.mcaactivities.registry.ModEntities;
import dev.otectus.mcaactivities.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/**
 * MOD-bus client initialization: renderers, keybinds, and passive-vs-open screen routing.
 */
@Mod.EventBusSubscriber(modid = McaActivitiesMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientInit {
    private ClientInit() {}

    @SubscribeEvent
    public static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> ClientPacketHandler.setSink(new ClientPacketHandler.ClientSink() {
            @Override
            public void onOpenChess(S2COpenChessScreenPacket pkt) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof ChessScreen cs && cs.matchId().equals(pkt.matchId())) {
                    cs.updateState(pkt);
                } else if (pkt.openScreen() || pkt.awaitingPromotionChoice()) {
                    // Passive updates (openScreen=false) NEVER reopen a screen dismissed with Escape!
                    mc.setScreen(new ChessScreen(pkt));
                }
            }

            @Override
            public void onOpenDice(S2COpenDiceScreenPacket pkt) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof DiceScreen ds && ds.matchId().equals(pkt.matchId())) {
                    ds.updateState(pkt);
                } else {
                    mc.setScreen(new DiceScreen(pkt));
                }
            }

            @Override
            public void onOpenTtcGame(S2COpenTtcGameScreenPacket pkt) {
                Minecraft mc = Minecraft.getInstance();
                if ("connect_four".equals(pkt.gameType())) {
                    if (mc.screen instanceof ConnectFourScreen c4 && c4.matchId().equals(pkt.matchId())) {
                        c4.updateState(pkt);
                    } else if (pkt.openScreen()) {
                        mc.setScreen(new ConnectFourScreen(pkt));
                    }
                } else {
                    if (mc.screen instanceof TicTacToeScreen ttt && ttt.matchId().equals(pkt.matchId())) {
                        ttt.updateState(pkt);
                    } else if (pkt.openScreen()) {
                        mc.setScreen(new TicTacToeScreen(pkt));
                    }
                }
            }

            @Override
            public void onOpenActivitySelection(S2COpenActivitySelectionPacket pkt) {
                Minecraft mc = Minecraft.getInstance();
                playUiChime(mc);
                mc.setScreen(new ActivitySelectionScreen(pkt));
            }

            @Override
            public void onOpenJournal(S2COpenJournalPacket pkt) {
                Minecraft mc = Minecraft.getInstance();
                if (mc.screen instanceof ActivityJournalScreen js) {
                    js.updateState(pkt);
                } else if (!ActivitiesPresentationHooks.shouldSuppressStandaloneJournalScreen()) {
                    if (mc.screen == null && ActivitiesPresentationHooks.tryInterceptJournalOpen()) {
                        return;
                    }
                    mc.setScreen(new ActivityJournalScreen(pkt));
                }
            }

            @Override
            public void onHudSync(S2CActivityHudSyncPacket pkt) {
                // HUD reads ClientPacketHandler.lastHudSync().
            }

            @Override
            public void onOpenBoardChallenge(S2COpenBoardChallengePacket pkt) {
                Minecraft mc = Minecraft.getInstance();
                playUiChime(mc);
                mc.setScreen(new BoardChallengeScreen(pkt));
            }

            @Override
            public void onReservationSync(S2CBoardReservationSyncPacket pkt) {
                // Stored in ClientPacketHandler for client-side world click gating.
            }
        }));
    }

    @SubscribeEvent
    public static void onRegisterKeys(RegisterKeyMappingsEvent event) {
        event.register(Keybinds.OPEN_JOURNAL);
        event.register(Keybinds.QUICK_INVITE);
        event.register(Keybinds.OPEN_BOARD_VIEW);
    }

    @SubscribeEvent
    public static void onRegisterRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(ModEntities.SEAT.get(), SeatEntityRenderer::new);
        event.registerBlockEntityRenderer(ModBlockEntities.CHESSBOARD.get(), ChessboardBlockEntityRenderer::new);
    }

    private static void playUiChime(Minecraft mc) {
        if (ActivitiesConfig.CLIENT.enableSounds.get() && mc.player != null) {
            mc.getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.INVITATION_CHIME.get(), 1.0f));
        }
    }
}
