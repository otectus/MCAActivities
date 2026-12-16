package dev.otectus.mcaactivities.core.game.dice;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.GameStatus;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * Server-authoritative Tavern Dice match state.
 * Rules: 3 rounds; 2d6 per turn; optional single reroll of one die; sudden-death tie-breaker if leaders tie.
 */
public final class TavernDiceMatchState {
    public static final int STANDARD_ROUNDS = 3;
    public static final int MAX_TIEBREAKER_ROUND = 10;

    public enum TurnPhase {
        AWAITING_INITIAL_ROLL,
        AWAITING_REROLL_OR_KEEP
    }

    public static final class Seat {
        private final UUID participantId;
        private final String displayName;
        private final boolean npc;
        private final double riskTolerance;
        private int cumulativeScore;
        private final List<Integer> roundScores = new ArrayList<>();
        private boolean activeInTieBreaker = true;

        public Seat(UUID participantId, String displayName, boolean npc, double riskTolerance) {
            this.participantId = participantId;
            this.displayName = displayName == null ? "Player" : displayName;
            this.npc = npc;
            this.riskTolerance = Math.max(0.0, Math.min(1.0, riskTolerance));
        }

        public UUID getParticipantId() { return participantId; }
        public String getDisplayName() { return displayName; }
        public boolean isNpc() { return npc; }
        public double getRiskTolerance() { return riskTolerance; }
        public int getCumulativeScore() { return cumulativeScore; }
        public List<Integer> getRoundScores() { return Collections.unmodifiableList(roundScores); }
        public boolean isActiveInTieBreaker() { return activeInTieBreaker; }

        void addScore(int delta) {
            this.cumulativeScore += delta;
            this.roundScores.add(delta);
        }

        public void restoreScores(int cumulative, List<Integer> scores, boolean activeTie) {
            this.cumulativeScore = cumulative;
            this.roundScores.clear();
            this.roundScores.addAll(scores);
            this.activeInTieBreaker = activeTie;
        }

        void setActiveInTieBreaker(boolean active) {
            this.activeInTieBreaker = active;
        }
    }

    private final UUID matchId;
    private final List<Seat> seats;
    private final Set<UUID> spectators = new LinkedHashSet<>();
    private final Random rng;

    private GameStatus status = GameStatus.ACTIVE;
    private GameEndReason endReason = GameEndReason.NONE;
    private UUID winnerId;
    private int currentRound = 1;
    private int currentSeatIndex = 0;
    private TurnPhase turnPhase = TurnPhase.AWAITING_INITIAL_ROLL;
    private int currentDieA;
    private int currentDieB;
    private boolean rerolledThisTurn;
    private boolean tieBreakerActive;
    private long revision = 1L;
    private String lastRollSummary = "";

    public TavernDiceMatchState(UUID matchId, List<Seat> seats, Random rng) {
        if (seats == null || seats.size() < 2 || seats.size() > 6) {
            throw new IllegalArgumentException("Tavern Dice requires 2..6 seats");
        }
        this.matchId = matchId;
        this.seats = new ArrayList<>(seats);
        this.rng = rng == null ? new Random() : rng;
    }

    public UUID getMatchId() { return matchId; }
    public List<Seat> getSeats() { return Collections.unmodifiableList(seats); }
    public Set<UUID> getSpectators() { return Collections.unmodifiableSet(spectators); }
    public GameStatus getStatus() { return status; }
    public GameEndReason getEndReason() { return endReason; }
    public UUID getWinnerId() { return winnerId; }
    public int getCurrentRound() { return currentRound; }
    public int getCurrentSeatIndex() { return currentSeatIndex; }
    public Seat getCurrentSeat() { return seats.get(currentSeatIndex); }
    public TurnPhase getTurnPhase() { return turnPhase; }
    public int getCurrentDieA() { return currentDieA; }
    public int getCurrentDieB() { return currentDieB; }
    public boolean isRerolledThisTurn() { return rerolledThisTurn; }
    public boolean isTieBreakerActive() { return tieBreakerActive; }
    public long getRevision() { return revision; }
    public String getLastRollSummary() { return lastRollSummary; }

    public boolean isParticipant(UUID id) {
        if (id == null) return false;
        for (Seat s : seats) {
            if (s.getParticipantId().equals(id)) return true;
        }
        return false;
    }

    public void addSpectator(UUID id) {
        if (id != null && !isParticipant(id)) {
            spectators.add(id);
        }
    }

    public GameActionResult rollInitial(UUID actorId, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        Seat current = getCurrentSeat();
        if (!current.getParticipantId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", revision);
        }
        if (turnPhase != TurnPhase.AWAITING_INITIAL_ROLL) {
            return GameActionResult.rejected("game.mcaactivities.already_rolled", revision);
        }
        currentDieA = 1 + rng.nextInt(6);
        currentDieB = 1 + rng.nextInt(6);
        rerolledThisTurn = false;
        turnPhase = TurnPhase.AWAITING_REROLL_OR_KEEP;
        lastRollSummary = current.getDisplayName() + ":" + currentDieA + "+" + currentDieB;
        revision++;
        return GameActionResult.ok(revision, false, GameEndReason.NONE, null);
    }

    public GameActionResult rerollDie(UUID actorId, int dieIndex, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        Seat current = getCurrentSeat();
        if (!current.getParticipantId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", revision);
        }
        if (turnPhase != TurnPhase.AWAITING_REROLL_OR_KEEP || rerolledThisTurn) {
            return GameActionResult.rejected("game.mcaactivities.reroll_not_allowed", revision);
        }
        if (dieIndex != 0 && dieIndex != 1) {
            return GameActionResult.rejected("game.mcaactivities.invalid_die_index", revision);
        }
        if (dieIndex == 0) {
            currentDieA = 1 + rng.nextInt(6);
        } else {
            currentDieB = 1 + rng.nextInt(6);
        }
        rerolledThisTurn = true;
        return lockScoreAndAdvanceTurn(current);
    }

    public GameActionResult keepRoll(UUID actorId, long expectedRevision) {
        if (status.isTerminal()) {
            return GameActionResult.rejected("game.mcaactivities.already_finished", revision);
        }
        if (expectedRevision > 0 && expectedRevision != revision) {
            return GameActionResult.rejected("game.mcaactivities.stale_revision", revision);
        }
        Seat current = getCurrentSeat();
        if (!current.getParticipantId().equals(actorId)) {
            return GameActionResult.rejected("game.mcaactivities.not_your_turn", revision);
        }
        if (turnPhase != TurnPhase.AWAITING_REROLL_OR_KEEP) {
            return GameActionResult.rejected("game.mcaactivities.must_roll_first", revision);
        }
        return lockScoreAndAdvanceTurn(current);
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
        Seat best = null;
        for (Seat s : seats) {
            if (!s.getParticipantId().equals(actorId)) {
                if (best == null || s.getCumulativeScore() > best.getCumulativeScore()) {
                    best = s;
                }
            }
        }
        winnerId = best == null ? null : best.getParticipantId();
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

    public TavernDiceMatchState createRematch(UUID newMatchId, Random newRng) {
        List<Seat> fresh = new ArrayList<>(seats.size());
        for (Seat s : seats) {
            fresh.add(new Seat(s.getParticipantId(), s.getDisplayName(), s.isNpc(), s.getRiskTolerance()));
        }
        return new TavernDiceMatchState(newMatchId, fresh, newRng);
    }

    private GameActionResult lockScoreAndAdvanceTurn(Seat current) {
        int sum = currentDieA + currentDieB;
        current.addScore(sum);
        lastRollSummary = current.getDisplayName() + "=" + currentDieA + "+" + currentDieB + "(" + sum + ")";
        turnPhase = TurnPhase.AWAITING_INITIAL_ROLL;
        rerolledThisTurn = false;

        int nextSeat = findNextEligibleSeat(currentSeatIndex + 1);
        if (nextSeat >= 0) {
            currentSeatIndex = nextSeat;
            revision++;
            return GameActionResult.ok(revision, false, GameEndReason.NONE, null);
        }

        // End of round!
        if (currentRound < STANDARD_ROUNDS) {
            currentRound++;
            currentSeatIndex = findNextEligibleSeat(0);
            revision++;
            return GameActionResult.ok(revision, false, GameEndReason.NONE, null);
        }

        // Evaluate leader(s)
        int maxScore = Integer.MIN_VALUE;
        for (Seat s : seats) {
            if ((!tieBreakerActive || s.isActiveInTieBreaker()) && s.getCumulativeScore() > maxScore) {
                maxScore = s.getCumulativeScore();
            }
        }
        List<Seat> leaders = new ArrayList<>();
        for (Seat s : seats) {
            if ((!tieBreakerActive || s.isActiveInTieBreaker()) && s.getCumulativeScore() == maxScore) {
                leaders.add(s);
            } else {
                s.setActiveInTieBreaker(false);
            }
        }

        if (leaders.size() == 1 || currentRound >= MAX_TIEBREAKER_ROUND) {
            status = GameStatus.COMPLETED;
            endReason = leaders.size() == 1 ? GameEndReason.HIGH_SCORE : GameEndReason.DRAW_AGREEMENT;
            winnerId = leaders.size() == 1 ? leaders.get(0).getParticipantId() : null;
            revision++;
            return GameActionResult.ok(revision, true, endReason, winnerId);
        }

        // Start sudden-death tie-breaker round for tied leaders
        tieBreakerActive = true;
        currentRound++;
        for (Seat l : leaders) {
            l.setActiveInTieBreaker(true);
        }
        currentSeatIndex = findNextEligibleSeat(0);
        revision++;
        return GameActionResult.ok(revision, false, GameEndReason.NONE, null);
    }

    private int findNextEligibleSeat(int startIdx) {
        for (int i = startIdx; i < seats.size(); i++) {
            if (!tieBreakerActive || seats.get(i).isActiveInTieBreaker()) {
                return i;
            }
        }
        return -1;
    }

    public int getHighestNonCurrentScore() {
        UUID curId = getCurrentSeat().getParticipantId();
        int max = 0;
        for (Seat s : seats) {
            if (!s.getParticipantId().equals(curId)) {
                max = Math.max(max, s.getCumulativeScore());
            }
        }
        return max;
    }

    public void restoreMatchProgress(GameStatus savedStatus, GameEndReason savedEndReason, UUID savedWinner,
                                     int savedRound, int savedSeatIdx, TurnPhase savedPhase,
                                     int dieA, int dieB, boolean rerolled, boolean tieBreaker, long savedRevision) {
        this.status = savedStatus;
        this.endReason = savedEndReason;
        this.winnerId = savedWinner;
        this.currentRound = Math.max(1, savedRound);
        this.currentSeatIndex = Math.max(0, Math.min(seats.size() - 1, savedSeatIdx));
        this.turnPhase = savedPhase;
        this.currentDieA = dieA;
        this.currentDieB = dieB;
        this.rerolledThisTurn = rerolled;
        this.tieBreakerActive = tieBreaker;
        this.revision = Math.max(1L, savedRevision);
    }
}
