package dev.otectus.mcaactivities.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.Optional;
import java.util.UUID;

/**
 * Bridge contract connecting server-authoritative tabletop matches to physical in-world board blocks
 * (such as Table Top Craft boards or native MCA: Activities boards).
 *
 * <p>All extended capabilities are provided via backwards-compatible {@code default} methods so third-party
 * bridges compiled against 0.1.0 continue to function unchanged.
 */
public interface TabletopBoardBridge {

    enum CapabilityState {
        ABSENT,
        DISABLED,
        INCOMPATIBLE,
        PARTIAL,
        OPERATIONAL
    }

    /**
     * Typed physical move request applied to a reserved board.
     *
     * @param gameId           canonical game ID (chess, connect_four, tic_tac_toe)
     * @param fromIdx          chess source square (0..63), Connect Four column (0..6), or Tic-Tac-Toe cell (0..8)
     * @param toIdx            chess destination square (0..63), Connect Four landing row (0..5), or -1
     * @param promotionChar    'q','r','b','n' or '\0' for non-promotion
     * @param capture          whether move is a chess capture
     * @param enPassant        whether move is chess en passant
     * @param checkmate        whether move delivers chess checkmate
     * @param victory          whether move wins Connect Four / Tic-Tac-Toe
     * @param whiteCastled     whether White has castled after this position (for controlled rebuilds)
     * @param blackCastled     whether Black has castled after this position (for controlled rebuilds)
     * @param expectedPostState authoritative post-move serialized board state (FEN / C4 columns / TTT string)
     * @param humanActor       non-null ONLY when a real human player performed this move (for native advancements)
     */
    record MoveCommand(
            ResourceLocation gameId,
            int fromIdx,
            int toIdx,
            char promotionChar,
            boolean capture,
            boolean enPassant,
            boolean checkmate,
            boolean victory,
            boolean whiteCastled,
            boolean blackCastled,
            String expectedPostState,
            ServerPlayer humanActor
    ) {}

    /**
     * Outcome of applying a typed move onto a physical board.
     *
     * @param applied             whether the physical board accepted the move or started its animation
     * @param pendingAnimation    true when the board started a timed animation and will commit asynchronously
     * @param animationDurationMs estimated animation duration in ms when pendingAnimation is true
     * @param readbackState       immediate physical board state readback when !pendingAnimation (may be empty)
     * @param failureReason       machine-readable diagnostic reason when !applied
     */
    record MoveApplyResult(
            boolean applied,
            boolean pendingAnimation,
            long animationDurationMs,
            String readbackState,
            String failureReason
    ) {
        public static MoveApplyResult immediate(String readback) {
            return new MoveApplyResult(true, false, 0L, readback == null ? "" : readback, "");
        }

        public static MoveApplyResult animated(long durationMs) {
            return new MoveApplyResult(true, true, Math.max(0L, durationMs), "", "");
        }

        public static MoveApplyResult failed(String reason) {
            return new MoveApplyResult(false, false, 0L, "", reason == null ? "unknown" : reason);
        }
    }

    /**
     * Snapshot of a physical chess clock block.
     *
     * @param leftTimeMs    displayed left timer in milliseconds
     * @param rightTimeMs   displayed right timer in milliseconds
     * @param pressedButton "NONE", "LEFT", or "RIGHT"
     * @param facingName    horizontal facing name ("north", "south", "east", "west")
     */
    record ClockSnapshot(long leftTimeMs, long rightTimeMs, String pressedButton, String facingName) {
        public boolean isRunning() {
            return !"NONE".equals(pressedButton);
        }
    }

    /**
     * Authoritative sync update for a paired physical chess clock.
     *
     * @param leftTimeMs    target left timer in milliseconds
     * @param rightTimeMs   target right timer in milliseconds
     * @param pressedButton "NONE", "LEFT", or "RIGHT"
     * @param flagFall      true to emit the single redstone pulse and flag-fall sound
     */
    record ClockSyncCommand(long leftTimeMs, long rightTimeMs, String pressedButton, boolean flagFall) {}

    String bridgeId();

    int priority();

    /** Returns the game ID supported by the block at pos (e.g. mcaactivities:chess), or empty. */
    Optional<ResourceLocation> detectBoardGame(ServerLevel level, BlockPos pos);

    /** Reads the current serialized board state string (e.g. FEN for chess, columns for connect four). */
    Optional<String> readBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId);

    /** Applies the authoritative state string onto the physical board block and syncs tracking clients. */
    boolean writeBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId,
                            String stateString, int fromIdx, int toIdx, boolean capture);

    /** Notifies physical board of an animated match reset. */
    void resetBoard(ServerLevel level, BlockPos pos, ResourceLocation gameId);

    /** Optional physical turn timer sync (e.g. adjacent TTC ChessTimerBlock). */
    default void syncTurnTimer(ServerLevel level, BlockPos pos, UUID activeMatchId, boolean whiteTurn) {}

    /** Capability level reported for a specific game ID on this bridge. */
    default CapabilityState capabilityFor(ResourceLocation gameId) {
        return CapabilityState.OPERATIONAL;
    }

    /** True if this bridge can safely run managed matches for {@code gameId}. */
    default boolean supportsManagedGame(ResourceLocation gameId) {
        return capabilityFor(gameId) == CapabilityState.OPERATIONAL;
    }

    /** Stable fingerprint of the placed board block (registry ID + horizontal facing) for tamper/replacement checks. */
    default Optional<String> boardFingerprint(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) return Optional.empty();
        var state = level.getBlockState(pos);
        var key = net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKey(state.getBlock());
        return Optional.of(key == null ? state.getBlock().getDescriptionId() : key.toString());
    }

    /** True while the physical board is in the middle of a timed move animation or pending promotion state. */
    default boolean isBoardBusy(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        return false;
    }

    /**
     * True ONLY while a timed piece-slide animation timer is still counting down (excluding
     * post-slide promotion latches so authoritative promotions commit immediately on timer == 0, MA-012).
     */
    default boolean isBoardAnimationTimerActive(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        return isBoardBusy(level, pos, gameId);
    }

    /** Applies a single validated move using the board's native move/animation path where supported. */
    default MoveApplyResult applyTypedMove(ServerLevel level, BlockPos pos, MoveCommand command) {
        boolean ok = writeBoardState(level, pos, command.gameId(), command.expectedPostState(),
                command.fromIdx(), command.toIdx(), command.capture());
        if (!ok) return MoveApplyResult.failed("write_failed");
        return MoveApplyResult.immediate(readBoardState(level, pos, command.gameId()).orElse(""));
    }

    /**
     * Completes a pending pawn promotion on the physical board (used after a timed chess animation ends
     * or when completing an already-animated pawn landing).
     */
    default MoveApplyResult completePendingPromotion(ServerLevel level, BlockPos pos, char promotionChar,
                                                     String expectedPostFen, boolean whiteCastled, boolean blackCastled,
                                                     boolean checkmate, ServerPlayer humanActor) {
        boolean ok = writeBoardState(level, pos, new ResourceLocation("mcaactivities", "chess"),
                expectedPostFen, -1, -1, false);
        return ok ? MoveApplyResult.immediate(expectedPostFen) : MoveApplyResult.failed("promo_write_failed");
    }

    /** Updates optional 3D source-square selection highlights for a chess board (-1 clears selection). */
    default void applyChessSelectionHighlight(ServerLevel level, BlockPos pos, int sourceSquare) {}

    /** Controlled board rebuild preserving castling/first-move flags where supported. */
    default boolean rebuildChessBoard(ServerLevel level, BlockPos pos, String fen,
                                      boolean whiteCastled, boolean blackCastled) {
        return writeBoardState(level, pos, new ResourceLocation("mcaactivities", "chess"), fen, -1, -1, false);
    }

    /** True if {@code pos} holds a supported physical chess clock block. */
    default boolean detectClock(ServerLevel level, BlockPos pos) {
        return false;
    }

    /** Reads the current state of a physical chess clock block. */
    default Optional<ClockSnapshot> readClock(ServerLevel level, BlockPos pos) {
        return Optional.empty();
    }

    /** Applies authoritative time/button state to a paired physical chess clock block. */
    default boolean writeClock(ServerLevel level, BlockPos pos, ClockSyncCommand command) {
        return false;
    }
}
