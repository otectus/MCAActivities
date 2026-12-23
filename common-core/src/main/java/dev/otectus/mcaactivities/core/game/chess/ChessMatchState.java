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
 * draw offers, resignation, spectators, exact repetition reconstruction across restarts,
 * and monotonic revision validation.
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

    private String initialFen;
    private ChessPosition position;
    private GameStatus status = GameStatus.ACTIVE;
    private GameEndReason endReason = GameEndReason.NONE;
    private UUID winnerId;
    private UUID drawOfferedBy;
    private int lastDrawOfferPly = -100;
    private final List<String> uciHistory = new ArrayList<>();
    private final List<String> sanHistory = new ArrayList<>();
    private final List<Long> positionHistoryHashes = new ArrayList<>();
    private final Map<Long, Integer> repetitionCounts = new HashMap<>();
    private boolean historyComplete = true;
    private boolean customSetup = false;
    private boolean practiceMatch = false;
    private boolean whiteHasCastled = false;
    private boolean blackHasCastled = false;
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
        this.initialFen = this.position.toFen();
        this.customSetup = !ChessPosition.START_FEN.equals(this.initialFen);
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
    public String getInitialFen() { return initialFen; }
    public ChessPosition getPosition() { return position; }
    public GameStatus getStatus() { return status; }
    public GameEndReason getEndReason() { return endReason; }
    public UUID getWinnerId() { return winnerId; }
    public UUID getDrawOfferedBy() { return drawOfferedBy; }
    public int getLastDrawOfferPly() { return lastDrawOfferPly; }
    public List<String> getUciHistory() { return Collections.unmodifiableList(uciHistory); }
    public List<String> getSanHistory() { return Collections.unmodifiableList(sanHistory); }
    public boolean isHistoryComplete() { return historyComplete; }
    public boolean isCustomSetup() { return customSetup; }
    public boolean isPracticeMatch() { return practiceMatch; }
    public boolean hasWhiteCastled() { return whiteHasCastled; }
    public boolean hasBlackCastled() { return blackHasCastled; }
    public long getRevision() { return revision; }
    public int getLastFrom() { return lastFrom; }
    public int getLastTo() { return lastTo; }

    public void setCustomSetup(boolean customSetup) { this.customSetup = customSetup; }
    public void setPracticeMatch(boolean practiceMatch) { this.practiceMatch = practiceMatch; }
    public void setCastledFlags(boolean whiteCastled, boolean blackCastled) {
        this.whiteHasCastled = whiteCastled;
        this.blackHasCastled = blackCastled;
    }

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

    public int currentRepetitionCount() {
        return repetitionCounts.getOrDefault(position.repetitionHash(), 1);
    }

    /** Returns the sequence of repetition hashes along the game so search avoids/seeks repetitions accurately. */
    public long[] repetitionHistoryForSearch() {
        int n = positionHistoryHashes.size();
        long[] out = new long[n];
        for (int i = 0; i < n; i++) {
            out[i] = positionHistoryHashes.get(i);
        }
        return out;
    }

    public ChessMatchState copy() {
        ChessMatchState c = new ChessMatchState(matchId, whitePlayerId, whiteName, whiteIsNpc,
                blackPlayerId, blackName, blackIsNpc, this.position);
        c.initialFen = this.initialFen;
        c.status = this.status;
        c.endReason = this.endReason;
        c.winnerId = this.winnerId;
        c.drawOfferedBy = this.drawOfferedBy;
        c.lastDrawOfferPly = this.lastDrawOfferPly;
        c.uciHistory.clear();
        c.uciHistory.addAll(this.uciHistory);
        c.sanHistory.clear();
        c.sanHistory.addAll(this.sanHistory);
        c.positionHistoryHashes.clear();
        c.positionHistoryHashes.addAll(this.positionHistoryHashes);
        c.repetitionCounts.clear();
        c.repetitionCounts.putAll(this.repetitionCounts);
        c.historyComplete = this.historyComplete;
        c.customSetup = this.customSetup;
        c.practiceMatch = this.practiceMatch;
        c.whiteHasCastled = this.whiteHasCastled;
        c.blackHasCastled = this.blackHasCastled;
        c.revision = this.revision;
        c.lastFrom = this.lastFrom;
        c.lastTo = this.lastTo;
        c.spectators.addAll(this.spectators);
        return c;
    }

    public GameActionResult submitMove(UUID actorId, int from, int to, PieceType promotion, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        if (actorId == null || !activePlayerId().equals(actorId)) {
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
        PieceColor moverColor = position.sideToMove();
        String san = ChessMoveGenerator.toSan(position, move, legalMoves);
        position = position.apply(move);
        if (move.isCastling()) {
            if (moverColor == PieceColor.WHITE) whiteHasCastled = true;
            else blackHasCastled = true;
        }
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
            lastDrawOfferPly = uciHistory.size();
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

    public void declinePendingDrawOffer() {
        if (drawOfferedBy != null) {
            drawOfferedBy = null;
            revision++;
        }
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

    public GameActionResult flagFall(UUID flaggedPlayerId) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (!isParticipant(flaggedPlayerId)) {
            return GameActionResult.rejected("game.mcaactivities.not_participant", revision);
        }
        status = GameStatus.COMPLETED;
        endReason = GameEndReason.FLAG_FALL;
        winnerId = flaggedPlayerId.equals(whitePlayerId) ? blackPlayerId : whitePlayerId;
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
        ChessMatchState next = swapColors
                ? new ChessMatchState(newMatchId, blackPlayerId, blackName, blackIsNpc,
                        whitePlayerId, whiteName, whiteIsNpc, ChessPosition.standard())
                : new ChessMatchState(newMatchId, whitePlayerId, whiteName, whiteIsNpc,
                        blackPlayerId, blackName, blackIsNpc, ChessPosition.standard());
        next.setPracticeMatch(this.practiceMatch);
        return next;
    }

    private int recordPositionRepetition() {
        long rep = position.repetitionHash();
        positionHistoryHashes.add(rep);
        int count = repetitionCounts.getOrDefault(rep, 0) + 1;
        repetitionCounts.put(rep, count);
        return count;
    }

    public void restoreHistoryAndRepetition(List<String> restoredUci, List<String> restoredSan,
                                            GameStatus savedStatus, GameEndReason savedReason,
                                            UUID savedWinner, int savedLastFrom, int savedLastTo,
                                            long savedRevision) {
        restoreHistoryAndRepetition(ChessPosition.START_FEN, restoredUci, restoredSan,
                savedStatus, savedReason, savedWinner, savedLastFrom, savedLastTo, savedRevision, null);
    }

    /**
     * Reconstructs exact repetition counts and castled flags by replaying validated UCI history
     * from the true initial FEN. If replay does not match the saved position (e.g., legacy 0.1.0 save
     * from a custom setup), keeps the verified current position with historyComplete = false.
     */
    public void restoreHistoryAndRepetition(String savedInitialFen, List<String> restoredUci, List<String> restoredSan,
                                            GameStatus savedStatus, GameEndReason savedReason,
                                            UUID savedWinner, int savedLastFrom, int savedLastTo,
                                            long savedRevision, UUID savedDrawOfferedBy) {
        this.uciHistory.clear();
        if (restoredUci != null) this.uciHistory.addAll(restoredUci);
        this.sanHistory.clear();
        if (restoredSan != null) this.sanHistory.addAll(restoredSan);
        this.status = savedStatus == null ? GameStatus.ACTIVE : savedStatus;
        this.endReason = savedReason == null ? GameEndReason.NONE : savedReason;
        this.winnerId = savedWinner;
        this.lastFrom = savedLastFrom;
        this.lastTo = savedLastTo;
        this.revision = Math.max(1L, savedRevision);
        this.drawOfferedBy = savedDrawOfferedBy;

        String initFen = (savedInitialFen != null && !savedInitialFen.isBlank())
                ? savedInitialFen
                : ChessPosition.START_FEN;
        this.initialFen = initFen;
        this.customSetup = !ChessPosition.START_FEN.equals(initFen);

        // Attempt exact replay from initialFen to rebuild repetitionCounts and positionHistoryHashes!
        boolean replayedOk = false;
        Map<Long, Integer> rebuiltCounts = new HashMap<>();
        List<Long> rebuiltHashes = new ArrayList<>();
        boolean wCastled = false;
        boolean bCastled = false;
        try {
            ChessPosition cursor = ChessPosition.fromFen(initFen);
            long h0 = cursor.repetitionHash();
            rebuiltHashes.add(h0);
            rebuiltCounts.put(h0, 1);

            boolean allMovesValid = true;
            for (String uci : this.uciHistory) {
                Optional<ChessMove> moveOpt = parseUciLegalMove(cursor, uci);
                if (moveOpt.isEmpty()) {
                    allMovesValid = false;
                    break;
                }
                ChessMove m = moveOpt.get();
                if (m.isCastling()) {
                    if (cursor.sideToMove() == PieceColor.WHITE) wCastled = true;
                    else bCastled = true;
                }
                cursor = cursor.apply(m);
                long h = cursor.repetitionHash();
                rebuiltHashes.add(h);
                rebuiltCounts.merge(h, 1, Integer::sum);
            }
            if (allMovesValid && cursor.toPhysicalKey().equals(this.position.toPhysicalKey())) {
                // Preserve exact halfmove/fullmove from replayed cursor if current matched placement/turn/castling/ep
                replayedOk = true;
                this.whiteHasCastled = wCastled;
                this.blackHasCastled = bCastled;
            }
        } catch (IllegalArgumentException ignored) {
            replayedOk = false;
        }

        this.repetitionCounts.clear();
        this.positionHistoryHashes.clear();
        if (replayedOk) {
            this.repetitionCounts.putAll(rebuiltCounts);
            this.positionHistoryHashes.addAll(rebuiltHashes);
            this.historyComplete = true;
        } else {
            long curHash = this.position.repetitionHash();
            this.positionHistoryHashes.add(curHash);
            this.repetitionCounts.put(curHash, 1);
            this.historyComplete = this.uciHistory.isEmpty();
        }
    }

    public static Optional<ChessMove> parseUciLegalMove(ChessPosition pos, String uci) {
        if (pos == null || uci == null || uci.length() < 4 || uci.length() > 5) {
            return Optional.empty();
        }
        int from = Square.fromAlgebraic(uci.substring(0, 2));
        int to = Square.fromAlgebraic(uci.substring(2, 4));
        PieceType promo = uci.length() == 5 ? PieceType.fromPromoChar(uci.charAt(4)) : null;
        if (from < 0 || to < 0) return Optional.empty();
        if (uci.length() == 5 && promo == null) return Optional.empty();
        return ChessMoveGenerator.findLegalMove(pos, from, to, promo);
    }
}
