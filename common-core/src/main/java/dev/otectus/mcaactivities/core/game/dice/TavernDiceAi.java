package dev.otectus.mcaactivities.core.game.dice;

/**
 * Expected-value and situational risk AI for Tavern Dice NPCs.
 */
public final class TavernDiceAi {
    public enum Decision {
        KEEP,
        REROLL_DIE_A,
        REROLL_DIE_B
    }

    private TavernDiceAi() {}

    /**
     * Decides whether to keep or reroll the lower die.
     * Expected value of a fresh d6 is 3.5; risk-tolerant or trailing players gamble on 4s too.
     */
    public static Decision chooseAction(TavernDiceMatchState state) {
        TavernDiceMatchState.Seat seat = state.getCurrentSeat();
        int dieA = state.getCurrentDieA();
        int dieB = state.getCurrentDieB();
        int low = Math.min(dieA, dieB);
        int threshold = 3;

        int roundsLeft = Math.max(0, TavernDiceMatchState.STANDARD_ROUNDS - state.getCurrentRound());
        int deficit = state.getHighestNonCurrentScore() - (seat.getCumulativeScore() + dieA + dieB);
        if (roundsLeft == 0 && deficit > 0) {
            threshold = deficit >= 2 ? 5 : 4;
        } else if (seat.getRiskTolerance() >= 0.72 && low <= 4) {
            threshold = 4;
        } else if (seat.getRiskTolerance() <= 0.25 && low >= 3) {
            threshold = 2;
        }

        if (low <= threshold) {
            return dieA <= dieB ? Decision.REROLL_DIE_A : Decision.REROLL_DIE_B;
        }
        return Decision.KEEP;
    }
}
