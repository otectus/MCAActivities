package dev.otectus.mcaactivities.api;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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

    record ClockSnapshot(long leftTimeMs, long rightTimeMs, String pressedButton, String facingName) {
        public boolean isRunning() {
            return !"NONE".equals(pressedButton);
        }
    }

    record ClockSyncCommand(long leftTimeMs, long rightTimeMs, String pressedButton, boolean flagFall) {}

    String bridgeId();

    int priority();

    Optional<ResourceLocation> detectBoardGame(ServerLevel level, BlockPos pos);

    Optional<String> readBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId);

    boolean writeBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId,
                            String stateString, int fromIdx, int toIdx, boolean capture);

    void resetBoard(ServerLevel level, BlockPos pos, ResourceLocation gameId);

    default void syncTurnTimer(ServerLevel level, BlockPos pos, UUID activeMatchId, boolean whiteTurn) {}

    default CapabilityState capabilityFor(ResourceLocation gameId) {
        return CapabilityState.OPERATIONAL;
    }

    default boolean supportsManagedGame(ResourceLocation gameId) {
        return capabilityFor(gameId) == CapabilityState.OPERATIONAL;
    }

    default Optional<String> boardFingerprint(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) return Optional.empty();
        var state = level.getBlockState(pos);
        var key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return Optional.of(key == null ? state.getBlock().getDescriptionId() : key.toString());
    }

    default boolean isBoardBusy(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        return false;
    }

    default boolean isBoardAnimationTimerActive(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        return isBoardBusy(level, pos, gameId);
    }

    default MoveApplyResult applyTypedMove(ServerLevel level, BlockPos pos, MoveCommand command) {
        boolean ok = writeBoardState(level, pos, command.gameId(), command.expectedPostState(),
                command.fromIdx(), command.toIdx(), command.capture());
        if (!ok) return MoveApplyResult.failed("write_failed");
        return MoveApplyResult.immediate(readBoardState(level, pos, command.gameId()).orElse(""));
    }

    default MoveApplyResult completePendingPromotion(ServerLevel level, BlockPos pos, char promotionChar,
                                                     String expectedPostFen, boolean whiteCastled, boolean blackCastled,
                                                     boolean checkmate, ServerPlayer humanActor) {
        boolean ok = writeBoardState(level, pos, ResourceLocation.fromNamespaceAndPath("mcaactivities", "chess"),
                expectedPostFen, -1, -1, false);
        return ok ? MoveApplyResult.immediate(expectedPostFen) : MoveApplyResult.failed("promo_write_failed");
    }

    default void applyChessSelectionHighlight(ServerLevel level, BlockPos pos, int sourceSquare) {}

    default boolean rebuildChessBoard(ServerLevel level, BlockPos pos, String fen,
                                      boolean whiteCastled, boolean blackCastled) {
        return writeBoardState(level, pos, ResourceLocation.fromNamespaceAndPath("mcaactivities", "chess"), fen, -1, -1, false);
    }

    default boolean detectClock(ServerLevel level, BlockPos pos) {
        return false;
    }

    default Optional<ClockSnapshot> readClock(ServerLevel level, BlockPos pos) {
        return Optional.empty();
    }

    default boolean writeClock(ServerLevel level, BlockPos pos, ClockSyncCommand command) {
        return false;
    }
}
