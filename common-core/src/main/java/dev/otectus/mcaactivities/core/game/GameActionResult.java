package dev.otectus.mcaactivities.core.game;

import java.util.UUID;

public record GameActionResult(
        boolean accepted,
        String messageKey,
        long newRevision,
        boolean gameEnded,
        GameEndReason endReason,
        UUID winnerId
) {
    public static GameActionResult ok(long revision, boolean ended, GameEndReason reason, UUID winner) {
        return new GameActionResult(true, "game.mcaactivities.ok", revision, ended, reason, winner);
    }

    public static GameActionResult rejected(String messageKey, long currentRevision) {
        return new GameActionResult(false, messageKey, currentRevision, false, GameEndReason.NONE, null);
    }
}
