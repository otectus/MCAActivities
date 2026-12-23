package dev.otectus.mcaactivities.network;

import dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket;
import dev.otectus.mcaactivities.network.packets.C2SBoardChallengePacket;
import dev.otectus.mcaactivities.network.packets.C2SChessActionPacket;
import dev.otectus.mcaactivities.network.packets.C2SDiceActionPacket;
import dev.otectus.mcaactivities.network.packets.C2SInvitationActionPacket;
import dev.otectus.mcaactivities.network.packets.C2STtcGameActionPacket;
import dev.otectus.mcaactivities.network.packets.S2CActivityHudSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2CBoardReservationSyncPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenActivitySelectionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenBoardChallengePacket;
import dev.otectus.mcaactivities.network.packets.S2COpenChessScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenDiceScreenPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenJournalPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenTtcGameScreenPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

public final class ActivitiesNetwork {
    public static final String PROTOCOL = "2";

    private ActivitiesNetwork() {}

    public static void registerPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(PROTOCOL);

        registrar.playToClient(
                S2COpenChessScreenPacket.TYPE,
                S2COpenChessScreenPacket.STREAM_CODEC,
                S2COpenChessScreenPacket::handle
        );
        registrar.playToClient(
                S2COpenDiceScreenPacket.TYPE,
                S2COpenDiceScreenPacket.STREAM_CODEC,
                S2COpenDiceScreenPacket::handle
        );
        registrar.playToClient(
                S2COpenTtcGameScreenPacket.TYPE,
                S2COpenTtcGameScreenPacket.STREAM_CODEC,
                S2COpenTtcGameScreenPacket::handle
        );
        registrar.playToClient(
                S2COpenActivitySelectionPacket.TYPE,
                S2COpenActivitySelectionPacket.STREAM_CODEC,
                S2COpenActivitySelectionPacket::handle
        );
        registrar.playToClient(
                S2COpenJournalPacket.TYPE,
                S2COpenJournalPacket.STREAM_CODEC,
                S2COpenJournalPacket::handle
        );
        registrar.playToClient(
                S2CActivityHudSyncPacket.TYPE,
                S2CActivityHudSyncPacket.STREAM_CODEC,
                S2CActivityHudSyncPacket::handle
        );
        registrar.playToClient(
                S2COpenBoardChallengePacket.TYPE,
                S2COpenBoardChallengePacket.STREAM_CODEC,
                S2COpenBoardChallengePacket::handle
        );
        registrar.playToClient(
                S2CBoardReservationSyncPacket.TYPE,
                S2CBoardReservationSyncPacket.STREAM_CODEC,
                S2CBoardReservationSyncPacket::handle
        );

        registrar.playToServer(
                C2SChessActionPacket.TYPE,
                C2SChessActionPacket.STREAM_CODEC,
                C2SChessActionPacket::handle
        );
        registrar.playToServer(
                C2SDiceActionPacket.TYPE,
                C2SDiceActionPacket.STREAM_CODEC,
                C2SDiceActionPacket::handle
        );
        registrar.playToServer(
                C2STtcGameActionPacket.TYPE,
                C2STtcGameActionPacket.STREAM_CODEC,
                C2STtcGameActionPacket::handle
        );
        registrar.playToServer(
                C2SInvitationActionPacket.TYPE,
                C2SInvitationActionPacket.STREAM_CODEC,
                C2SInvitationActionPacket::handle
        );
        registrar.playToServer(
                C2SActivityControlPacket.TYPE,
                C2SActivityControlPacket.STREAM_CODEC,
                C2SActivityControlPacket::handle
        );
        registrar.playToServer(
                C2SBoardChallengePacket.TYPE,
                C2SBoardChallengePacket.STREAM_CODEC,
                C2SBoardChallengePacket::handle
        );
    }

    public static void sendToPlayer(ServerPlayer player, CustomPacketPayload packet) {
        if (player != null) {
            PacketDistributor.sendToPlayer(player, packet);
        }
    }

    public static void sendToServer(CustomPacketPayload packet) {
        PacketDistributor.sendToServer(packet);
    }
}
