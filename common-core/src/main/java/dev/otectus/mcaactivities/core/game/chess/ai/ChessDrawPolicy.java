package dev.otectus.mcaactivities.core.game.chess.ai;

import dev.otectus.mcaactivities.core.game.NpcGameProfile;
import dev.otectus.mcaactivities.core.game.chess.ChessMatchState;

/**
 * Reasoned villager draw policy: accepts or claims draws when avoiding a likely loss or in dead-equal
 * late games, declines ordinary draw offers when clearly winning, and avoids spam offers.
 */
public final class ChessDrawPolicy {
    private static final int OFFER_COOLDOWN_PLIES = 12;

    private ChessDrawPolicy() {}

    /**
     * Should the villager claim a legal threefold repetition or 50-move draw?
     * @param evalFromNpcPerspective positive means NPC is ahead, negative means NPC is behind.
     */
    public static boolean shouldClaimDraw(ChessMatchState match, int evalFromNpcPerspective,
                                          NpcGameProfile.PlayStyle style) {
        if (match == null || match.getStatus().isTerminal()) return false;
        if (!match.canClaimThreefoldRepetition() && !match.canClaimFiftyMoveRule()) return false;
        double drawBias = style == null ? 0.5 : style.drawWillingness();
        // Always claim if losing or clearly worse; decline claiming if clearly winning
        int threshold = (int) Math.round(-40 + drawBias * 140); // roughly -40 to +100 cp
        return evalFromNpcPerspective <= threshold;
    }

    /**
     * Should the villager accept a human's pending draw offer?
     */
    public static boolean shouldAcceptDrawOffer(ChessMatchState match, int evalFromNpcPerspective,
                                                NpcGameProfile.PlayStyle style) {
        if (match == null || match.getStatus().isTerminal() || match.getDrawOfferedBy() == null) {
            return false;
        }
        // Clearly winning -> decline!
        if (evalFromNpcPerspective >= 120) {
            return false;
        }
        // Clearly losing -> accept!
        if (evalFromNpcPerspective <= -100) {
            return true;
        }
        // Near-equal: depend on move count, halfmove clock, and drawWillingness temperament
        double drawBias = style == null ? 0.5 : style.drawWillingness();
        int plies = match.getUciHistory().size();
        if (plies < 16 && evalFromNpcPerspective > -40) {
            return false; // Don't immediately accept opening draws unless losing
        }
        int acceptThreshold = (int) Math.round(-30 + drawBias * 90 + (match.getPosition().halfmoveClock() >= 30 ? 35 : 0));
        return evalFromNpcPerspective <= acceptThreshold;
    }

    /**
     * Should the villager offer a draw on its turn (without spamming)?
     */
    public static boolean shouldOfferDraw(ChessMatchState match, int evalFromNpcPerspective,
                                          NpcGameProfile.PlayStyle style) {
        if (match == null || match.getStatus().isTerminal() || match.getDrawOfferedBy() != null) {
            return false;
        }
        int plies = match.getUciHistory().size();
        if (plies < 36 || (plies - match.getLastDrawOfferPly()) < OFFER_COOLDOWN_PLIES) {
            return false;
        }
        double drawBias = style == null ? 0.5 : style.drawWillingness();
        // Offer in genuinely dead-equal quiet positions (or high halfmove clock)
        boolean quietLong = match.getPosition().halfmoveClock() >= 40;
        return Math.abs(evalFromNpcPerspective) <= (quietLong ? 55 : 25) && drawBias >= 0.45;
    }
}
