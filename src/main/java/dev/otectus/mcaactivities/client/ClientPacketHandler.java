package dev.otectus.mcaactivities.client;

import dev.otectus.mcaactivities.network.packets.*;

/**
 * Physical-client packet sink (populated during {@code FMLClientSetupEvent} in {@link ClientInit}).
 */
public final class ClientPacketHandler {
    public interface ClientSink {
        void onOpenChess(S2COpenChessScreenPacket pkt);
        void onOpenDice(S2COpenDiceScreenPacket pkt);
        void onOpenTtcGame(S2COpenTtcGameScreenPacket pkt);
        void onOpenActivitySelection(S2COpenActivitySelectionPacket pkt);
        void onOpenJournal(S2COpenJournalPacket pkt);
        void onHudSync(S2CActivityHudSyncPacket pkt);
    }

    private static volatile ClientSink sink;
    private static S2CActivityHudSyncPacket lastHudSync = new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, "");

    private ClientPacketHandler() {}

    public static void setSink(ClientSink s) {
        sink = s;
    }

    public static S2CActivityHudSyncPacket lastHudSync() {
        return lastHudSync;
    }

    public static void handleOpenChess(S2COpenChessScreenPacket pkt) {
        if (sink != null) sink.onOpenChess(pkt);
    }

    public static void handleOpenDice(S2COpenDiceScreenPacket pkt) {
        if (sink != null) sink.onOpenDice(pkt);
    }

    public static void handleOpenTtcGame(S2COpenTtcGameScreenPacket pkt) {
        if (sink != null) sink.onOpenTtcGame(pkt);
    }

    public static void handleOpenActivitySelection(S2COpenActivitySelectionPacket pkt) {
        if (sink != null) sink.onOpenActivitySelection(pkt);
    }

    public static void handleOpenJournal(S2COpenJournalPacket pkt) {
        if (sink != null) sink.onOpenJournal(pkt);
    }

    public static void handleHudSync(S2CActivityHudSyncPacket pkt) {
        lastHudSync = pkt;
        if (sink != null) sink.onHudSync(pkt);
    }
}
