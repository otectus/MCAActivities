package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Optional;

/**
 * Two-way reflective TabletopBoardBridge connecting MCA: Activities matches to physical
 * Table Top Craft boards (Chess, Connect Four, Tic-Tac-Toe) in-world.
 */
public final class TableTopCraftBoardBridge implements TabletopBoardBridge {
    private static final ResourceLocation CHESS_ID = new ResourceLocation(TabletopGameId.CHESS);
    private static final ResourceLocation C4_ID = new ResourceLocation(TabletopGameId.CONNECT_FOUR);
    private static final ResourceLocation TTT_ID = new ResourceLocation(TabletopGameId.TIC_TAC_TOE);

    @Override
    public String bridgeId() {
        return "table_top_craft";
    }

    @Override
    public int priority() {
        return 100; // Priority #1 tabletop board when Table Top Craft is installed
    }

    public boolean isAvailable() {
        try {
            if (!ActivitiesConfig.COMMON.enableTableTopCraftIntegration.get()) return false;
        } catch (IllegalStateException ignored) {
        }
        return TableTopCraftBinding.live().status() == TableTopCraftBinding.Status.BOUND;
    }

    @Override
    public Optional<ResourceLocation> detectBoardGame(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null || !level.isLoaded(pos)) return Optional.empty();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return Optional.empty();
        var r = TableTopCraftBinding.live();
        if (r.cls(TableTopCraftBinding.CHESS_BE_CLASS).isInstance(be)) return Optional.of(CHESS_ID);
        if (r.cls(TableTopCraftBinding.C4_BE_CLASS).isInstance(be)) return Optional.of(C4_ID);
        if (r.cls(TableTopCraftBinding.TTT_BE_CLASS).isInstance(be)) return Optional.of(TTT_ID);
        return Optional.empty();
    }

    public boolean isBoardAnimationOrPromoBusy(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || !level.isLoaded(pos)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        var r = TableTopCraftBinding.live();
        if (be == null || !r.cls(TableTopCraftBinding.CHESS_BE_CLASS).isInstance(be)) return false;
        try {
            long timer = (long) r.handle(TableTopCraftBinding.CHESS_ANIM_TIMER_GET).invoke(be);
            boolean promo = (boolean) r.handle(TableTopCraftBinding.CHESS_GET_WAIT_PROMO).invoke(be);
            return timer > 0L || promo;
        } catch (Throwable t) {
            return false;
        }
    }

    @Override
    public Optional<String> readBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        if (!isAvailable() || !level.isLoaded(pos)) return Optional.empty();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return Optional.empty();
        var r = TableTopCraftBinding.live();
        try {
            if (CHESS_ID.equals(gameId) && r.cls(TableTopCraftBinding.CHESS_BE_CLASS).isInstance(be)) {
                Object board = r.handle(TableTopCraftBinding.CHESS_GET_BOARD).invoke(be);
                if (board != null) {
                    return Optional.ofNullable((String) r.handle(TableTopCraftBinding.FEN_CREATE_FEN).invoke(board));
                }
            } else if (C4_ID.equals(gameId) && r.cls(TableTopCraftBinding.C4_BE_CLASS).isInstance(be)) {
                String[] cols = (String[]) r.handle(TableTopCraftBinding.C4_GET_COLUMNS).invoke(be);
                if (cols != null && cols.length == 7) {
                    return Optional.of(String.join("/", cols));
                }
            } else if (TTT_ID.equals(gameId) && r.cls(TableTopCraftBinding.TTT_BE_CLASS).isInstance(be)) {
                return Optional.ofNullable((String) r.handle(TableTopCraftBinding.TTT_GET_GAME).invoke(be));
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    @Override
    public boolean writeBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId,
                                   String stateString, int fromIdx, int toIdx, boolean capture) {
        if (!isAvailable() || !level.isLoaded(pos) || stateString == null) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return false;
        var r = TableTopCraftBinding.live();
        BlockState blockState = level.getBlockState(pos);
        try {
            if (CHESS_ID.equals(gameId) && r.cls(TableTopCraftBinding.CHESS_BE_CLASS).isInstance(be)) {
                boolean valid = (boolean) r.handle(TableTopCraftBinding.FEN_IS_VALID).invoke(stateString);
                if (!valid) return false;
                Object board = r.handle(TableTopCraftBinding.FEN_CREATE_GAME).invoke(stateString);
                r.handle(TableTopCraftBinding.CHESS_SET_BOARD).invoke(be, board);
                Object log = r.handle(TableTopCraftBinding.CHESS_GET_MOVE_LOG).invoke(be);
                if (log != null) r.handle(TableTopCraftBinding.MOVE_LOG_CLEAR).invoke(log);
                r.handle(TableTopCraftBinding.CHESS_SET_HUMAN_PIECE).invoke(be, (Object) null);
                r.handle(TableTopCraftBinding.CHESS_SET_SOURCE_TILE).invoke(be, (Object) null);
                r.handle(TableTopCraftBinding.CHESS_SET_WAIT_PROMO).invoke(be, false);
                r.handle(TableTopCraftBinding.CHESS_SET_PROMO_COORD).invoke(be, (byte) -1);
                r.handle(TableTopCraftBinding.CHESS_ANIM_TIMER_SET).invoke(be, 0L);
                r.handle(TableTopCraftBinding.CHESS_MOVE_SET).invoke(be, (Object) null);
                r.handle(TableTopCraftBinding.CHESS_TRANSITION_SET).invoke(be, (Object) null);
                be.setChanged();
                level.sendBlockUpdated(pos, blockState, blockState, 2);
                r.handle(TableTopCraftBinding.NET_CHESS_ANIM_1).invoke(level, pos, (byte) 0);
                return true;
            } else if (C4_ID.equals(gameId) && r.cls(TableTopCraftBinding.C4_BE_CLASS).isInstance(be)) {
                // Rebuild columns cleanly via reset + addPieceToColumn if single move, else full reset+replay
                r.handle(TableTopCraftBinding.C4_RESET).invoke(be);
                String[] cols = stateString.split("/");
                // Place alternating gold/iron pieces matching saved grid state
                ListOfMoves replay = reconstructAlternatingMoves(cols);
                for (byte col : replay.columns) {
                    r.handle(TableTopCraftBinding.C4_ADD_PIECE).invoke(be, col);
                }
                be.setChanged();
                level.sendBlockUpdated(pos, blockState, blockState, 2);
                if (fromIdx >= 0 && fromIdx < 7) {
                    r.handle(TableTopCraftBinding.NET_C4_ANIM).invoke(level, pos, (byte) fromIdx);
                }
                return true;
            } else if (TTT_ID.equals(gameId) && r.cls(TableTopCraftBinding.TTT_BE_CLASS).isInstance(be)) {
                r.handle(TableTopCraftBinding.TTT_SET_GAME).invoke(be, stateString);
                be.setChanged();
                level.sendBlockUpdated(pos, blockState, blockState, 2);
                return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    @Override
    public void resetBoard(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        if (!isAvailable() || !level.isLoaded(pos)) return;
        if (CHESS_ID.equals(gameId)) {
            writeBoardState(level, pos, gameId, "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1", -1, -1, false);
        } else if (C4_ID.equals(gameId)) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) return;
            try {
                TableTopCraftBinding.live().handle(TableTopCraftBinding.C4_RESET).invoke(be);
                be.setChanged();
                level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 2);
            } catch (Throwable ignored) {
            }
        } else if (TTT_ID.equals(gameId)) {
            BlockEntity be = level.getBlockEntity(pos);
            if (be == null) return;
            try {
                TableTopCraftBinding.live().handle(TableTopCraftBinding.TTT_SET_GAME).invoke(be, "---/---/---");
                TableTopCraftBinding.live().handle(TableTopCraftBinding.TTT_RESET_FRAMES).invoke(be);
                be.setChanged();
                level.sendBlockUpdated(pos, level.getBlockState(pos), level.getBlockState(pos), 2);
            } catch (Throwable ignored) {
            }
        }
    }

    private record ListOfMoves(java.util.List<Byte> columns) {}

    private static ListOfMoves reconstructAlternatingMoves(String[] cols) {
        java.util.List<Byte> gold = new java.util.ArrayList<>();
        java.util.List<Byte> iron = new java.util.ArrayList<>();
        for (int c = 0; c < Math.min(7, cols.length); c++) {
            String s = cols[c];
            for (int r = 0; r < Math.min(6, s.length()); r++) {
                char ch = s.charAt(r);
                if (ch == 'g') gold.add((byte) c);
                else if (ch == 'i') iron.add((byte) c);
            }
        }
        java.util.List<Byte> interleaved = new java.util.ArrayList<>(gold.size() + iron.size());
        int n = Math.max(gold.size(), iron.size());
        for (int i = 0; i < n; i++) {
            if (i < gold.size()) interleaved.add(gold.get(i));
            if (i < iron.size()) interleaved.add(iron.get(i));
        }
        return new ListOfMoves(interleaved);
    }
}
