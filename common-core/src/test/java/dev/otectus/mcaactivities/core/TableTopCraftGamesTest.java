package dev.otectus.mcaactivities.core;

import dev.otectus.mcaactivities.core.game.GameActionResult;
import dev.otectus.mcaactivities.core.game.GameEndReason;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourAi;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeAi;
import dev.otectus.mcaactivities.core.game.ttc.TicTacToeMatchState;
import org.junit.jupiter.api.Test;

import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TableTopCraftGamesTest {

    @Test
    void connectFourCodecWinAndAiBlock() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        ConnectFourMatchState match = new ConnectFourMatchState(UUID.randomUUID(), p1, "P1", false, p2, "NPC", true);
        assertEquals(ConnectFourMatchState.EMPTY_TTC_GAME, match.toTtcGameString());

        // P1 builds 3 in col 0 -> AI MUST block col 0
        assertTrue(match.dropPiece(p1, 0, match.getRevision()).accepted());
        assertTrue(match.dropPiece(p2, 3, match.getRevision()).accepted());
        assertTrue(match.dropPiece(p1, 0, match.getRevision()).accepted());
        assertTrue(match.dropPiece(p2, 4, match.getRevision()).accepted());
        assertTrue(match.dropPiece(p1, 0, match.getRevision()).accepted());
        assertEquals(0, ConnectFourAi.chooseColumn(match, 2, new Random(1L)));

        // Round-trip via TTC string
        String encoded = match.toTtcGameString();
        assertTrue(ConnectFourMatchState.isValidTtcGameString(encoded));
        ConnectFourMatchState restored = new ConnectFourMatchState(UUID.randomUUID(), p1, "P1", false, p2, "NPC", true);
        restored.loadFromTtcColumns(encoded.split("/"));
        assertEquals(encoded, restored.toTtcGameString());
        assertEquals(match.getTurn(), restored.getTurn());
    }

    @Test
    void ticTacToeCodecAndWin() {
        UUID p1 = UUID.randomUUID();
        UUID p2 = UUID.randomUUID();
        TicTacToeMatchState match = new TicTacToeMatchState(UUID.randomUUID(), p1, "X", false, p2, "O", true);
        assertEquals("---/---/---", match.toTtcGameString());

        assertTrue(match.playCell(p1, 0, match.getRevision()).accepted());
        assertTrue(match.playCell(p2, 3, match.getRevision()).accepted());
        assertTrue(match.playCell(p1, 1, match.getRevision()).accepted());
        assertEquals(2, TicTacToeAi.chooseCell(match, 2, new Random(1L))); // Blocks winning square 2
        assertTrue(match.playCell(p2, 4, match.getRevision()).accepted());
        GameActionResult win = match.playCell(p1, 2, match.getRevision());
        assertTrue(win.gameEnded());
        assertEquals(GameEndReason.THREE_IN_ROW, win.endReason());
        assertEquals(p1, win.winnerId());
        assertEquals("XXX/OO-/---", match.toTtcGameString());

        assertTrue(TicTacToeMatchState.isValidTtcGameString(match.toTtcGameString()));
    }
}
