package dev.otectus.mcaactivities.compat;

import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBoardBridge;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftGeometry;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies exact Table Top Craft 6.1.2 coordinate math across all four horizontal facings,
 * positive/zero/negative world coordinates, Connect Four playable faces, Tic-Tac-Toe 9 cells,
 * chess timer button sides, and first-move castling flag encoding.
 */
class TableTopCraftGeometryTest {

    @Test
    void chessE2ToE4MapsTo52To36AcrossAllFourFacingsAndNegativeCoords() {
        BlockPos[] origins = {BlockPos.ZERO, new BlockPos(15, 64, 22), new BlockPos(-12, 70, -35)};
        for (BlockPos pos : origins) {
            // NORTH: col=4 -> x=4.5/8=0.5625; e2 rowFromTop=6 -> z=6.5/8=0.8125; e4 rowFromTop=4 -> z=4.5/8=0.5625
            assertEquals(52, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.NORTH, Direction.UP,
                    new Vec3(pos.getX() + 0.5625, pos.getY() + 0.85, pos.getZ() + 0.8125)));
            assertEquals(36, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.NORTH, Direction.UP,
                    new Vec3(pos.getX() + 0.5625, pos.getY() + 0.85, pos.getZ() + 0.5625)));

            // SOUTH: 180 deg rotation -> col=4 is xIdx=3 (0.4375); rowFromTop=6 is zIdx=1 (0.1875); rowFromTop=4 is zIdx=3 (0.4375)
            assertEquals(52, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.SOUTH, Direction.UP,
                    new Vec3(pos.getX() + 0.4375, pos.getY() + 0.85, pos.getZ() + 0.1875)));
            assertEquals(36, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.SOUTH, Direction.UP,
                    new Vec3(pos.getX() + 0.4375, pos.getY() + 0.85, pos.getZ() + 0.4375)));

            // EAST: col=4 is zIdx=4 (0.5625); rowFromTop=6 is xIdx=1 (0.1875); rowFromTop=4 is xIdx=3 (0.4375)
            assertEquals(52, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.EAST, Direction.UP,
                    new Vec3(pos.getX() + 0.1875, pos.getY() + 0.85, pos.getZ() + 0.5625)));
            assertEquals(36, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.EAST, Direction.UP,
                    new Vec3(pos.getX() + 0.4375, pos.getY() + 0.85, pos.getZ() + 0.5625)));

            // WEST: col=4 is zIdx=3 (0.4375); rowFromTop=6 is xIdx=6 (0.8125); rowFromTop=4 is xIdx=4 (0.5625)
            assertEquals(52, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.WEST, Direction.UP,
                    new Vec3(pos.getX() + 0.8125, pos.getY() + 0.85, pos.getZ() + 0.4375)));
            assertEquals(36, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.WEST, Direction.UP,
                    new Vec3(pos.getX() + 0.5625, pos.getY() + 0.85, pos.getZ() + 0.4375)));

            // Reject side click and low Y click
            assertEquals(-1, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.NORTH, Direction.NORTH,
                    new Vec3(pos.getX() + 0.5625, pos.getY() + 0.85, pos.getZ() + 0.8125)));
            assertEquals(-1, TableTopCraftGeometry.chessSquareFromHit(pos, Direction.NORTH, Direction.UP,
                    new Vec3(pos.getX() + 0.5625, pos.getY() + 0.5, pos.getZ() + 0.8125)));
        }
    }

    @Test
    void connectFourMapsColumns0Through6OnBothPlayableFacesForAllFacings() {
        BlockPos[] origins = {BlockPos.ZERO, new BlockPos(-7, 65, -19), new BlockPos(42, 70, 8)};
        for (BlockPos pos : origins) {
            for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
                for (Direction hitFace : new Direction[]{facing, facing.getOpposite()}) {
                    for (int col = 0; col < 7; col++) {
                        double along = 0.0625 + (col * 2 + 1) * 0.0625; // center of column slot
                        Vec3 hit = (facing == Direction.NORTH || facing == Direction.SOUTH)
                                ? new Vec3(pos.getX() + along, pos.getY() + 0.5, pos.getZ() + 0.5)
                                : new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + along);
                        assertEquals(col, TableTopCraftGeometry.connectFourColumnFromHit(pos, facing, hitFace, hit),
                                "Mismatch for pos=" + pos + " facing=" + facing + " face=" + hitFace + " col=" + col);
                    }
                }
                // Non-playable side face rejected
                assertEquals(-1, TableTopCraftGeometry.connectFourColumnFromHit(pos, facing, Direction.UP,
                        new Vec3(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)));
            }
        }
    }

    @Test
    void ticTacToeMapsAllNineCellsUniquelyAtPositiveZeroAndNegativeCoords() {
        BlockPos[] origins = {BlockPos.ZERO, new BlockPos(10, 64, 10), new BlockPos(-15, 64, -27)};
        double[] centers = {0.16, 0.50, 0.84};
        for (BlockPos pos : origins) {
            Set<Integer> seen = new HashSet<>();
            for (double dx : centers) {
                for (double dz : centers) {
                    int cell = TableTopCraftGeometry.ticTacToeCellFromHit(pos, Direction.UP,
                            new Vec3(pos.getX() + dx, pos.getY() + 0.1, pos.getZ() + dz));
                    assertTrue(cell >= 0 && cell < 9, "Cell out of bounds: " + cell);
                    seen.add(cell);
                }
            }
            assertEquals(9, seen.size(), "All 9 Tic-Tac-Toe cells must be uniquely reachable at " + pos);
            assertEquals(-1, TableTopCraftGeometry.ticTacToeCellFromHit(pos, Direction.NORTH,
                    new Vec3(pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5)));
        }
    }

    @Test
    void clockPressedButtonAndSideMappingMatchTtc612Inversion() {
        // In TTC 6.1.2, pressing LEFT decrements rightTimer and pressing RIGHT decrements leftTimer.
        assertEquals("RIGHT", TableTopCraftGeometry.pressedButtonForRunningSide(true, true));
        assertEquals("LEFT", TableTopCraftGeometry.pressedButtonForRunningSide(false, true));
        assertEquals("LEFT", TableTopCraftGeometry.pressedButtonForRunningSide(true, false));
        assertEquals("RIGHT", TableTopCraftGeometry.pressedButtonForRunningSide(false, false));

        assertEquals(Direction.WEST, TableTopCraftGeometry.clockLeftButtonSide(Direction.NORTH));
        assertEquals(Direction.EAST, TableTopCraftGeometry.clockRightButtonSide(Direction.NORTH));
        assertEquals(Direction.EAST, TableTopCraftGeometry.clockLeftButtonSide(Direction.SOUTH));
        assertEquals(Direction.WEST, TableTopCraftGeometry.clockRightButtonSide(Direction.SOUTH));
    }

    @Test
    void firstMoveEncodingNeverRestoresRevokedRookCastlingRights() {
        // Standard position has all 4 rooks + 2 kings + 16 pawns in first-move string.
        Set<String> std = Set.of(TableTopCraftBoardBridge.computeFirstMoveSquaresString(ChessPosition.START_FEN).split("/"));
        assertTrue(std.contains("60"));
        assertTrue(std.contains("63"));
        assertTrue(std.contains("56"));

        // White rook moved away from h1 and returned to h1 (castling rights only Qkq -> no K!).
        String rookReturnedFen = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w Qkq - 2 2";
        Set<String> encoded = Set.of(TableTopCraftBoardBridge.computeFirstMoveSquaresString(rookReturnedFen).split("/"));
        assertFalse(encoded.contains("63"), "Moved-and-returned h1 rook must NOT get isFirstMove restored");
        assertTrue(encoded.contains("56"), "Unmoved a1 rook keeps first-move flag");
        assertTrue(encoded.contains("60"), "Unmoved e1 king keeps first-move flag");

        // After castling with no rights left ("-"), neither king nor rooks get first-move restored.
        String postCastleFen = "rnbq1rk1/pppppppp/8/8/8/8/PPPPPPPP/RNBQ1RK1 w - - 2 5";
        Set<String> postCastle = Set.of(TableTopCraftBoardBridge.computeFirstMoveSquaresString(postCastleFen).split("/"));
        assertFalse(postCastle.contains("60"));
        assertFalse(postCastle.contains("63"));
        assertFalse(postCastle.contains("4"));
        assertFalse(postCastle.contains("7"));
    }
}
