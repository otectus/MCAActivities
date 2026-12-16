package dev.otectus.mcaactivities.core.game.chess;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative chess match state enforcing FIDE rules, claimable vs automatic draws,
 * draw offers, resignation, spectators, and monotonic revision validation.
 */
public final class ChessMatchState {
    private final UUID matchId;
    private final UUID whitePlayerId;
    private final UUID blackPlayerId;
    private final String whiteName;
    private final String blackName;
    private final boolean blackIsNpc;
    private final boolean whiteIsNpc;
    private final Set<UUID> spectators = new LinkedHashSet<>();

    private ChessPosition position;
    private GameStatus status = GameStatus.ACTIVE;
    private GameEndReason endReason = GameEndReason.NONE;
    private UUID winnerId;
    private UUID drawOfferedBy;
    private final List<String> uciHistory = new ArrayList<>();
    private final List<String> sanHistory = new ArrayList<>();
    private final Map<Long, Integer> repetitionCounts = new HashMap<>();
    private long revision = 1L;
    private int lastFrom = -1;
    private int lastTo = -1;

    public ChessMatchState(UUID matchId, UUID whitePlayerId, String whiteName, boolean whiteIsNpc,
                           UUID blackPlayerId, String blackName, boolean blackIsNpc, ChessPosition initial) {
        this.matchId = matchId;
        this.whitePlayerId = whitePlayerId;
        this.whiteName = whiteName == null ? "White" : whiteName;
        this.whiteIsNpc = whiteIsNpc;
        this.blackPlayerId = blackPlayerId;
        this.blackName = blackName == null ? "Black" : blackName;
        this.blackIsNpc = blackIsNpc;
        this.position = initial == null ? ChessPosition.standard() : initial;
        recordPositionRepetition();
    }

    public UUID getMatchId() { return matchId; }
    public UUID getWhitePlayerId() { return whitePlayerId; }
    public UUID getBlackPlayerId() { return blackPlayerId; }
    public String getWhiteName() { return whiteName; }
    public String getBlackName() { return blackName; }
    public boolean isWhiteNpc() { return whiteIsNpc; }
    public boolean isBlackNpc() { return blackIsNpc; }
    public Set<UUID> getSpectators() { return Collections.unmodifiableSet(spectators); }
    public ChessPosition getPosition() { return position; }
    public GameStatus getStatus() { return status; }
    public GameEndReason getEndReason() { return endReason; }
    public UUID getWinnerId() { return winnerId; }
    public UUID getDrawOfferedBy() { return drawOfferedBy; }
    public List<String> getUciHistory() { return Collections.unmodifiableList(uciHistory); }
    public List<String> getSanHistory() { return Collections.unmodifiableList(sanHistory); }
    public long getRevision() { return revision; }
    public int getLastFrom() { return lastFrom; }
    public int getLastTo() { return lastTo; }

    public void addSpectator(UUID id) {
        if (id != null && !id.equals(whitePlayerId) && !id.equals(blackPlayerId)) {
            spectators.add(id);
        }
    }

    public void removeSpectator(UUID id) {
        spectators.remove(id);
    }

    public boolean isParticipant(UUID id) {
        return id != null && (id.equals(whitePlayerId) || id.equals(blackPlayerId));
    }

    public UUID activePlayerId() {
        return position.sideToMove() == PieceColor.WHITE ? whitePlayerId : blackPlayerId;
    }

    public boolean isNpcTurn() {
        return position.sideToMove() == PieceColor.WHITE ? whiteIsNpc : blackIsNpc;
    }

    public boolean canClaimThreefoldRepetition() {
        return !status.isTerminal() && repetitionCounts.getOrDefault(position.repetitionHash(), 0) >= 3;
    }

    public boolean canClaimFiftyMoveRule() {
        return !status.isTerminal() && position.halfmoveClock() >= 100;
    }

    public GameActionResult submitMove(UUID actorId, int from, int to, PieceType promotion, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        if (!activePlayerId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", revision);
        }
        List<ChessMove> legalMoves = ChessMoveGenerator.generateLegalMoves(position);
        Optional<ChessMove> matched = legalMoves.stream()
                .filter(m -> m.sameCoreMove(from, to, promotion))
                .findFirst();
        if (matched.isEmpty()) {
            return GameActionResult.rejected("game.mcaactivities.illegal_move", revision);
        }
        ChessMove move = matched.get();
        String san = ChessMoveGenerator.toSan(position, move, legalMoves);
        position = position.apply(move);
        uciHistory.add(move.toUci());
        sanHistory.add(san);
        lastFrom = move.from();
        lastTo = move.to();
        drawOfferedBy = null;

        int repCount = recordPositionRepetition();
        revision++;

        // Automatic terminal checks
        List<ChessMove> nextLegal = ChessMoveGenerator.generateLegalMoves(position);
        if (nextLegal.isEmpty()) {
            if (position.isInCheck(position.sideToMove())) {
                status = GameStatus.COMPLETED;
                endReason = GameEndReason.CHECKMATE;
                winnerId = actorId;
            } else {
                status = GameStatus.COMPLETED;
                endReason = GameEndReason.STALEMATE;
                winnerId = null;
            }
        } else if (position.hasInsufficientMaterial()) {
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.DRAW_INSUFFICIENT_MATERIAL;
            winnerId = null;
        } else if (repCount >= 5) {
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.DRAW_FIVEFOLD_REPETITION;
            winnerId = null;
        } else if (position.halfmoveClock() >= 150) {
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.DRAW_SEVENTY_FIVE_MOVE;
            winnerId = null;
        }
        return GameActionResult.ok(revision, status.isTerminal(), endReason, winnerId);
    }

    public GameActionResult offerOrAcceptDraw(UUID actorId) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (!isParticipant(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", revision);
        }
        if (drawOfferedBy == null) {
            drawOfferedBy = actorId;
            revision++;
            return GameActionResult.ok(revision, false, GameEndReason.NONE, null);
        }
        if (drawOfferedBy.equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.draw_already_offered", revision);
        }
        status = GameStatus.COMPLETED;
        endReason = GameEndReason.DRAW_AGREEMENT;
        winnerId = null;
        revision++;
        return GameActionResult.ok(revision, true, endReason, null);
    }

    public GameActionResult claimDraw(UUID actorId) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (!isParticipant(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", revision);
        }
        if (canClaimThreefoldRepetition()) {
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.DRAW_THREEFOLD_REPETITION;
            winnerId = null;
            revision++;
            return GameActionResult.ok(revision, true, endReason, null);
        }
        if (canClaimFiftyMoveRule()) {
            status = GameStatus.COMPLETED;
            endReason = GameEndReason.DRAW_FIFTY_MOVE;
            winnerId = null;
            revision++;
            return GameActionResult.ok(revision, true, endReason, null);
        }
        return GameActionResult.rejected("game.mcaactivities.draw_not_claimable", revision);
    }

    public GameActionResult resign(UUID actorId) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (!isParticipant(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", revision);
        }
        status = GameStatus.COMPLETED;
        endReason = GameEndReason.RESIGNATION;
        winnerId = actorId.equals(whitePlayerId) ? blackPlayerId : whitePlayerId;
        revision++;
        return GameActionResult.ok(revision, true, endReason, winnerId);
    }

    public void abandon(GameEndReason reason) {
        if (!status.isTerminal()) {
            status = GameStatus.ABANDONED;
            endReason = reason == null ? GameEndReason.CANCELED : reason;
            winnerId = null;
            revision++;
        }
    }

    public ChessMatchState createRematch(UUID newMatchId, boolean swapColors) {
        if (swapColors) {
            return new ChessMatchState(newMatchId, blackPlayerId, blackName, blackIsNpc,
                    whitePlayerId, whiteName, whiteIsNpc, ChessPosition.standard());
        }
        return new ChessMatchState(newMatchId, whitePlayerId, whiteName, whiteIsNpc,
                blackPlayerId, blackName, blackIsNpc, ChessPosition.standard());
    }

    private int recordPositionRepetition() {
        long rep = position.repetitionHash();
        int count = repetitionCounts.getOrDefault(rep, 0) + 1;
        repetitionCounts.put(rep, count);
        return count;
    }

    public void restoreHistoryAndRepetition(List<String> restoredUci, List<String> restoredSan,
                                            GameStatus savedStatus, GameEndReason savedReason,
                                            UUID savedWinner, int savedLastFrom, int savedLastTo,
                                            long savedRevision) {
        this.uciHistory.clear();
        this.uciHistory.addAll(restoredUci);
        this.sanHistory.clear();
        this.sanHistory.addAll(restoredSan);
        this.status = savedStatus;
        this.endReason = savedReason;
        this.winnerId = savedWinner;
        this.lastFrom = savedLastFrom;
        this.lastTo = savedLastTo;
        this.revision = Math.max(1L, savedRevision);
    }
}
