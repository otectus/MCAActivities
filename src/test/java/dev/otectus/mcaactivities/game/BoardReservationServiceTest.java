package dev.otectus.mcaactivities.game;

import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies BoardReservationService atomicity, BlockPos.ZERO support, dimension separation,
 * actor/clock uniqueness, generation monotonicity, and clean release.
 */
class BoardReservationServiceTest {

    @Test
    void reservesOriginAndSeparatesDimensionsAtomically() {
        BoardReservationService svc = new BoardReservationService();
        BoardReservationService.BoardKey overworldZero = BoardReservationService.BoardKey.of("minecraft:overworld", BlockPos.ZERO);
        BoardReservationService.BoardKey netherZero = BoardReservationService.BoardKey.of("minecraft:the_nether", BlockPos.ZERO);
        BoardReservationService.BoardKey clockKey = new BoardReservationService.BoardKey("minecraft:overworld", 1, 0, 0);

        UUID p1 = UUID.randomUUID();
        UUID npc1 = UUID.randomUUID();
        UUID owner1 = UUID.randomUUID();
        UUID match1 = UUID.randomUUID();

        var r1 = svc.reserve(overworldZero, "mcaactivities:chess", "table_top_craft", "fp1",
                BoardReservationService.Kind.ACTIVE_MATCH, owner1, owner1, match1,
                List.of(p1, npc1), 100L, 0L, clockKey, 0L);
        assertTrue(r1.success());
        assertEquals(BlockPos.ZERO, r1.reservation().boardKey().toBlockPos());
        assertTrue(svc.getByBoard(overworldZero).isPresent());
        assertTrue(svc.getByClock(clockKey).isPresent());
        assertTrue(svc.getByMatch(match1).isPresent());
        assertTrue(svc.getByActor(p1).isPresent());
        assertTrue(svc.getByActor(npc1).isPresent());

        // Same board rejected cleanly
        var dupBoard = svc.reserve(overworldZero, "mcaactivities:chess", "table_top_craft", "fp1",
                BoardReservationService.Kind.INVITATION_HOLD, UUID.randomUUID(), null, null,
                List.of(UUID.randomUUID()), 105L, 500L, null, 0L);
        assertFalse(dupBoard.success());
        assertEquals("board_already_reserved", dupBoard.failureReason());

        // Conflicting actor on another board fails atomically without reserving the new board
        var dupActor = svc.reserve(netherZero, "mcaactivities:tic_tac_toe", "table_top_craft", "fp2",
                BoardReservationService.Kind.ACTIVE_MATCH, UUID.randomUUID(), null, UUID.randomUUID(),
                List.of(p1, UUID.randomUUID()), 105L, 0L, null, 0L);
        assertFalse(dupActor.success());
        assertEquals("actor_already_reserved", dupActor.failureReason());
        assertFalse(svc.isBoardReserved(netherZero));

        // Same BlockPos.ZERO in a different dimension with distinct actors succeeds
        UUID p2 = UUID.randomUUID();
        UUID npc2 = UUID.randomUUID();
        var r2 = svc.reserve(netherZero, "mcaactivities:connect_four", "table_top_craft", "fp2",
                BoardReservationService.Kind.ACTIVE_MATCH, UUID.randomUUID(), null, UUID.randomUUID(),
                List.of(p2, npc2), 110L, 0L, null, 0L);
        assertTrue(r2.success());
        assertTrue(r2.reservation().generation() > r1.reservation().generation());

        // Rematch promotion bumps generation and updates match index atomically
        UUID rematchId = UUID.randomUUID();
        var promoted = svc.replaceReservation(overworldZero, r1.reservation().generation(),
                BoardReservationService.Kind.ACTIVE_MATCH, owner1, owner1, rematchId,
                List.of(p1, npc1), 200L, 0L, clockKey, "fp1", true);
        assertTrue(promoted.success());
        assertTrue(promoted.reservation().generation() > r1.reservation().generation());
        assertTrue(svc.getByMatch(match1).isEmpty());
        assertTrue(svc.getByMatch(rematchId).isPresent());

        // Stale generation update rejected
        var stale = svc.replaceReservation(overworldZero, r1.reservation().generation(),
                BoardReservationService.Kind.PAUSED_RECOVERY, owner1, owner1, rematchId,
                List.of(p1, npc1), 210L, 500L, clockKey, "fp1", false);
        assertFalse(stale.success());
        assertEquals("stale_generation", stale.failureReason());

        // Release clears every reverse index
        assertTrue(svc.releaseByMatch(rematchId).isPresent());
        assertFalse(svc.isBoardReserved(overworldZero));
        assertFalse(svc.isClockReserved(clockKey));
        assertTrue(svc.getByActor(p1).isEmpty());
        assertTrue(svc.getByActor(npc1).isEmpty());
        assertTrue(svc.isBoardReserved(netherZero));
    }
}
