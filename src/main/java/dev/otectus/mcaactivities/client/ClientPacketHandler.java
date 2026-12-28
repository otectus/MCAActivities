package dev.otectus.mcaactivities.client;

import dev.otectus.mcaactivities.network.packets.*;
import net.minecraft.core.BlockPos;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Physical-client packet sink and world-first match state cache
 * (strictly invoked via DistExecutor on Dist.CLIENT).
 */
public final class ClientPacketHandler {
    public interface ClientSink {
        void onOpenChess(S2COpenChessScreenPacket pkt);
        void onOpenDice(S2COpenDiceScreenPacket pkt);
        void onOpenTtcGame(S2COpenTtcGameScreenPacket pkt);
        void onOpenActivitySelection(S2COpenActivitySelectionPacket pkt);
        void onOpenJournal(S2COpenJournalPacket pkt);
        void onHudSync(S2CActivityHudSyncPacket pkt);
        void onOpenBoardChallenge(S2COpenBoardChallengePacket pkt);
        void onReservationSync(S2CBoardReservationSyncPacket pkt);
    }

    private static volatile ClientSink sink;
    private static volatile S2CActivityHudSyncPacket lastHudSync =
            new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, "");
    private static volatile S2COpenChessScreenPacket lastChessState;
    private static volatile S2COpenTtcGameScreenPacket lastTtcState;
    private static volatile S2COpenJournalPacket lastJournal;
    private static volatile String reservedDimension = "";
    private static volatile Map<BlockPos, S2CBoardReservationSyncPacket.SpotDto> reservedSpots = Map.of();

    private ClientPacketHandler() {}

    public static void setSink(ClientSink s) {
        sink = s;
    }

    public static void clearSessionState() {
        lastHudSync = new S2CActivityHudSyncPacket(false, "", "", "", "", 0, false, "");
        lastChessState = null;
        lastTtcState = null;
        lastJournal = null;
        reservedDimension = "";
        reservedSpots = Map.of();
    }

    public static S2CActivityHudSyncPacket lastHudSync() {
        return lastHudSync;
    }

    public static S2COpenChessScreenPacket lastChessState() {
        return lastChessState;
    }

    public static S2COpenTtcGameScreenPacket lastTtcState() {
        return lastTtcState;
    }

    public static S2COpenJournalPacket lastJournal() {
        return lastJournal;
    }

    public static Optional<S2CBoardReservationSyncPacket.SpotDto> reservedSpot(String dimensionId, BlockPos pos) {
        if (dimensionId == null || pos == null || !dimensionId.equals(reservedDimension)) {
            return Optional.empty();
        }
        return Optional.ofNullable(reservedSpots.get(pos));
    }

    public static Optional<UUID> activeMatchIdForWorldPrompt() {
        S2COpenChessScreenPacket c = lastChessState;
        if (c != null && ("ACTIVE".equals(c.status()) || "PAUSED".equals(c.status()) || c.awaitingPromotionChoice())) {
            return Optional.of(c.matchId());
        }
        S2COpenTtcGameScreenPacket t = lastTtcState;
        if (t != null && ("ACTIVE".equals(t.status()) || "PAUSED".equals(t.status()))) {
            return Optional.of(t.matchId());
        }
        if (c != null) return Optional.of(c.matchId());
        if (t != null) return Optional.of(t.matchId());
        return Optional.empty();
    }

    public static void handleOpenChess(S2COpenChessScreenPacket pkt) {
        lastChessState = pkt;
        if (sink != null) sink.onOpenChess(pkt);
    }

    public static void handleOpenDice(S2COpenDiceScreenPacket pkt) {
        if (sink != null) sink.onOpenDice(pkt);
    }

    public static void handleOpenTtcGame(S2COpenTtcGameScreenPacket pkt) {
        lastTtcState = pkt;
        if (sink != null) sink.onOpenTtcGame(pkt);
    }

    public static void handleOpenActivitySelection(S2COpenActivitySelectionPacket pkt) {
        if (sink != null) sink.onOpenActivitySelection(pkt);
    }

    public static void handleOpenJournal(S2COpenJournalPacket pkt) {
        lastJournal = pkt;
        if (sink != null) sink.onOpenJournal(pkt);
    }

    public static void handleHudSync(S2CActivityHudSyncPacket pkt) {
        lastHudSync = pkt;
        if (sink != null) sink.onHudSync(pkt);
    }

    public static void handleOpenBoardChallenge(S2COpenBoardChallengePacket pkt) {
        if (sink != null) sink.onOpenBoardChallenge(pkt);
    }

    public static void handleReservationSync(S2CBoardReservationSyncPacket pkt) {
        Map<BlockPos, S2CBoardReservationSyncPacket.SpotDto> next = new HashMap<>();
        for (S2CBoardReservationSyncPacket.SpotDto s : pkt.spots()) {
            next.put(s.pos().immutable(), s);
        }
        reservedDimension = pkt.dimensionId();
        reservedSpots = Collections.unmodifiableMap(next);
        if (sink != null) sink.onReservationSync(pkt);
    }
}
