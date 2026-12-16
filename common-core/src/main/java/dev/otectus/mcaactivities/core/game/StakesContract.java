package dev.otectus.mcaactivities.core.game;

import java.util.UUID;

/**
 * Optional future wagering/stakes extension contract.
 * Version 0.1.0 ships with NoOpStakesContract (purely recreational gameplay).
 */
public interface StakesContract {
    boolean allowsStakes(String gameId, UUID matchId);

    void onMatchStarted(String gameId, UUID matchId);

    void onMatchSettled(String gameId, UUID matchId, UUID winnerId, boolean draw);

    StakesContract NO_OP = new StakesContract() {
        @Override
        public boolean allowsStakes(String gameId, UUID matchId) {
            return false;
        }

        @Override
        public void onMatchStarted(String gameId, UUID matchId) {}

        @Override
        public void onMatchSettled(String gameId, UUID matchId, UUID winnerId, boolean draw) {}
    };
}
