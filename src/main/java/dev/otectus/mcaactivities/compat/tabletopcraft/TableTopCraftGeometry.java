package dev.otectus.mcaactivities.compat.tabletopcraft;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Pure geometry and coordinate mapping verified against Table Top Craft 1.20.1-6.1.2 bytecode.
 *
 * <p>Used identically on both client and server (server always recomputes/validates hit coordinates)
 * so world-first clicking matches TTC's visual board pieces, Connect Four columns, Tic-Tac-Toe
 * cells, and Chess Timer buttons for every orientation, negative coordinate, and {@code BlockPos.ZERO}.
 */
public final class TableTopCraftGeometry {
    private TableTopCraftGeometry() {}

    /**
     * Maps a world hit on a TTC {@code ChessBlock} to a 0..63 square index (a8=0, h8=7, a1=56, h1=63),
     * or {@code -1} if the click is not on the playable top surface ({@code Direction.UP} and {@code y - pos.y > 0.7}).
     */
    public static int chessSquareFromHit(BlockPos pos, Direction boardFacing, Direction hitFace, Vec3 hitLocation) {
        if (pos == null || boardFacing == null || hitFace != Direction.UP || hitLocation == null) {
            return -1;
        }
        if (hitLocation.y - pos.getY() <= 0.7D) {
            return -1;
        }
        Direction facing = normalizeHorizontal(boardFacing);
        int rank = chessRank(hitLocation, facing) + 1; // 1..8
        int col = chessColumn(hitLocation, facing);    // 0..7
        return Mth.clamp((8 - rank) * 8 + col, 0, 63);
    }

    private static int chessRank(Vec3 hit, Direction facing) {
        double val = (facing == Direction.NORTH || facing == Direction.SOUTH) ? hit.z : hit.x;
        double pct = (val - Math.floor(val)) * 100.0D;
        int idx = Mth.clamp((int) Math.floor(pct / 12.5D), 0, 7);
        return (facing == Direction.SOUTH || facing == Direction.EAST) ? idx : (7 - idx);
    }

    private static int chessColumn(Vec3 hit, Direction facing) {
        double val = (facing == Direction.NORTH || facing == Direction.SOUTH) ? hit.x : hit.z;
        double pct = (val - Math.floor(val)) * 100.0D;
        int idx = Mth.clamp((int) Math.floor(pct / 12.5D), 0, 7);
        return (facing == Direction.SOUTH || facing == Direction.WEST) ? (7 - idx) : idx;
    }

    /**
     * Maps a world hit on a TTC {@code ConnectFourBlock} to a 0..6 column index,
     * or {@code -1} if outside either playable face or vertical/thickness bounds.
     */
    public static int connectFourColumnFromHit(BlockPos pos, Direction boardFacing, Direction hitFace, Vec3 hitLocation) {
        if (pos == null || boardFacing == null || hitFace == null || hitLocation == null) {
            return -1;
        }
        Direction facing = normalizeHorizontal(boardFacing);
        if (hitFace != facing && hitFace != facing.getOpposite()) {
            return -1;
        }
        double relY = hitLocation.y - pos.getY();
        if (relY <= 0.125D || relY >= 0.8125D) {
            return -1;
        }
        double val;
        if (facing == Direction.NORTH || facing == Direction.SOUTH) {
            double relZ = hitLocation.z - pos.getZ();
            if (relZ <= 0.44D || relZ >= 0.56D) return -1;
            val = hitLocation.x;
        } else {
            double relX = hitLocation.x - pos.getX();
            if (relX <= 0.44D || relX >= 0.56D) return -1;
            val = hitLocation.z;
        }
        double pct = (val - Math.floor(val)) * 100.0D;
        if (pct < 6.25D || pct >= 93.75D) {
            return -1;
        }
        int col = ((int) (Math.floor(pct / 6.25D) - 1.0D)) / 2;
        return (col >= 0 && col < 7) ? col : -1;
    }

    /**
     * Maps a world hit on the top face of a TTC {@code TicTacToeBlock} to a 0..8 cell index,
     * or {@code -1} if not clicking {@code Direction.UP}. Works identically at positive, zero,
     * and negative world coordinates.
     */
    public static int ticTacToeCellFromHit(BlockPos pos, Direction hitFace, Vec3 hitLocation) {
        if (pos == null || hitFace != Direction.UP || hitLocation == null) {
            return -1;
        }
        double tx = -hitLocation.x;
        tx = (tx - Math.floor(tx)) * 100.0D;
        int tile = Mth.clamp((int) (3.0D - Math.floor(tx / 33.3D)), 1, 3);

        double tz = -hitLocation.z;
        tz = (tz - Math.floor(tz)) * 100.0D;
        int col = Mth.clamp((int) (3.0D - Math.floor(tz / 33.3D)), 1, 3);

        int idx1 = Mth.clamp((3 - tile) * 3 + col, 1, 9);
        return idx1 - 1;
    }

    /**
     * Returns which physical side of a TTC {@code ChessTimerBlock} corresponds to the LEFT button
     * (whose press starts the RIGHT timer counting down in TTC 6.1.2).
     */
    public static Direction clockLeftButtonSide(Direction timerFacing) {
        return normalizeHorizontal(timerFacing).getCounterClockWise();
    }

    /**
     * Returns which physical side of a TTC {@code ChessTimerBlock} corresponds to the RIGHT button
     * (whose press starts the LEFT timer counting down in TTC 6.1.2).
     */
    public static Direction clockRightButtonSide(Direction timerFacing) {
        return normalizeHorizontal(timerFacing).getClockWise();
    }

    /**
     * Given a chess board facing and an adjacent chess clock facing, determines whether White's
     * clock is displayed on the LEFT side of the timer block (true) or the RIGHT side (false).
     *
     * <p>White's pieces stand on the {@code boardFacing.getOpposite()} side of the board;
     * Black's pieces stand on the {@code boardFacing} side. Whichever timer side aligns closer
     * to White's seat owns White's display.
     */
    public static boolean isWhiteOnLeftClockSide(Direction boardFacing, Direction timerFacing) {
        Direction whiteSide = whiteSeatSide(boardFacing);
        Direction leftSide = clockLeftButtonSide(timerFacing);
        Direction rightSide = clockRightButtonSide(timerFacing);
        if (leftSide == whiteSide) return true;
        if (rightSide == whiteSide) return false;
        // Fallback when timer is oriented parallel to the board ranks: match left/right by clockwise order.
        return timerFacing == normalizeHorizontal(boardFacing).getClockWise()
                || timerFacing == normalizeHorizontal(boardFacing);
    }

    /**
     * Returns the TTC {@code PressedButton} enum name that causes the active side's clock to run.
     * In TTC 6.1.2, {@code LEFT} runs {@code rightTimer} and {@code RIGHT} runs {@code leftTimer}.
     */
    public static String pressedButtonForRunningSide(boolean whiteToMove, boolean whiteOnLeftDisplay) {
        boolean leftTimerShouldRun = (whiteToMove == whiteOnLeftDisplay);
        return leftTimerShouldRun ? "RIGHT" : "LEFT";
    }

    /** Direction from a TTC chess board center toward White's side (rank 1). */
    public static Direction whiteSeatSide(Direction boardFacing) {
        return normalizeHorizontal(boardFacing).getOpposite();
    }

    /** Direction from a TTC chess board center toward Black's side (rank 8). */
    public static Direction blackSeatSide(Direction boardFacing) {
        return normalizeHorizontal(boardFacing);
    }

    /** Opposite seat directions for two players at a board of the given horizontal facing. */
    public static Direction[] seatSides(Direction boardFacing) {
        Direction f = normalizeHorizontal(boardFacing);
        return new Direction[]{f.getOpposite(), f};
    }

    public static Direction normalizeHorizontal(Direction dir) {
        if (dir == null || dir.getAxis().isVertical()) {
            return Direction.NORTH;
        }
        return dir;
    }
}
