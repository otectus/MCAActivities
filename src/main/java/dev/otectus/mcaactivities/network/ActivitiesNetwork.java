package dev.otectus.mcaactivities.network;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.network.packets.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;

public final class ActivitiesNetwork {
    private static final String PROTOCOL = "1";
    public static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(McaActivitiesMod.MOD_ID, "main"),
            () -> PROTOCOL,
            PROTOCOL::equals,
            PROTOCOL::equals
    );

    private static boolean registered = false;

    private ActivitiesNetwork() {}

    public static synchronized void register() {
        if (registered) return;
        registered = true;
        int id = 0;

        CHANNEL.registerMessage(id++, S2COpenChessScreenPacket.class,
                S2COpenChessScreenPacket::encode, S2COpenChessScreenPacket::decode,
                S2COpenChessScreenPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, S2COpenDiceScreenPacket.class,
                S2COpenDiceScreenPacket::encode, S2COpenDiceScreenPacket::decode,
                S2COpenDiceScreenPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, S2COpenTtcGameScreenPacket.class,
                S2COpenTtcGameScreenPacket::encode, S2COpenTtcGameScreenPacket::decode,
                S2COpenTtcGameScreenPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, S2COpenActivitySelectionPacket.class,
                S2COpenActivitySelectionPacket::encode, S2COpenActivitySelectionPacket::decode,
                S2COpenActivitySelectionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, S2COpenJournalPacket.class,
                S2COpenJournalPacket::encode, S2COpenJournalPacket::decode,
                S2COpenJournalPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, S2CActivityHudSyncPacket.class,
                S2CActivityHudSyncPacket::encode, S2CActivityHudSyncPacket::decode,
                S2CActivityHudSyncPacket::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));

        CHANNEL.registerMessage(id++, C2SChessActionPacket.class,
                C2SChessActionPacket::encode, C2SChessActionPacket::decode,
                C2SChessActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, C2SDiceActionPacket.class,
                C2SDiceActionPacket::encode, C2SDiceActionPacket::decode,
                C2SDiceActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, C2STtcGameActionPacket.class,
                C2STtcGameActionPacket::encode, C2STtcGameActionPacket::decode,
                C2STtcGameActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, C2SInvitationActionPacket.class,
                C2SInvitationActionPacket::encode, C2SInvitationActionPacket::decode,
                C2SInvitationActionPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));

        CHANNEL.registerMessage(id++, C2SActivityControlPacket.class,
                C2SActivityControlPacket::encode, C2SActivityControlPacket::decode,
                C2SActivityControlPacket::handle, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void sendToPlayer(ServerPlayer player, Object packet) {
        if (player != null) {
            CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), packet);
        }
    }

    public static void sendToServer(Object packet) {
        CHANNEL.sendToServer(packet);
    }
}
