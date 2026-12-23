package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.core.game.ttc.ConnectFourMatchState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Authoritative, zero-static-linkage bridge between MCA: Activities and Table Top Craft (Forge 1.20.1).
 *
 * <p>Uses TTC's native move/animation/log/particle/advancement pathways rather than destructive
 * whole-board overwrites:
 * <ul>
 *   <li><b>Chess:</b> native {@code MoveFactory.createMove} + {@code BaseChessPlayer.makeMove},
 *       respecting animations on/off, preserving {@code ChessMoveLog}, promoting via
 *       {@code Board$Builder} + {@code PawnPromotion}, preserving {@code isFirstMove}/castled flags
 *       on controlled rebuilds via 4-arg {@code FenUtil.createGameFromFEN}, and firing TTC
 *       advancements ONLY for real human moves.</li>
 *   <li><b>Connect Four:</b> single incremental {@code addPieceToColumn(byte)} with readback
 *       verification and exact {@code 6 * column + landingRow} animation index (zero color-grouping
 *       reconstruction).</li>
 *   <li><b>Tic-Tac-Toe:</b> single cell mark via {@code setTicTacToeGame} + {@code setTicTacToeFrameAt(0, cell)},
 *       preserving existing animation frames and custom marker colors.</li>
 *   <li><b>Chess Timer:</b> independent optional clock detection, read, write, redstone pulse, and sound.</li>
 * </ul>
 */
public final class TableTopCraftBoardBridge implements TabletopBoardBridge {
    private static final Logger LOG = LoggerFactory.getLogger("McaActivities/TtcBridge");
    private static final ResourceLocation CHESS_ID = new ResourceLocation(TabletopGameId.CHESS);
    private static final ResourceLocation C4_ID = new ResourceLocation(TabletopGameId.CONNECT_FOUR);
    private static final ResourceLocation TTT_ID = new ResourceLocation(TabletopGameId.TIC_TAC_TOE);

    @Override
    public String bridgeId() {
        return "table_top_craft";
    }

    @Override
    public int priority() {
        return 100;
    }

    public boolean isConfigEnabled() {
        try {
            return ActivitiesConfig.COMMON.enableTableTopCraftIntegration.get();
        } catch (IllegalStateException ignored) {
            return true;
        }
    }

    public boolean isModInstalled() {
        try {
            ModList mods = ModList.get();
            if (mods != null && mods.isLoaded("table_top_craft")) return true;
        } catch (Throwable ignored) {
        }
        return TableTopCraftBinding.live().status() != TableTopCraftBinding.Status.ABSENT;
    }

    public boolean isAvailable() {
        return capabilityFor(CHESS_ID) == CapabilityState.OPERATIONAL
                || capabilityFor(C4_ID) == CapabilityState.OPERATIONAL
                || capabilityFor(TTT_ID) == CapabilityState.OPERATIONAL;
    }

    @Override
    public CapabilityState capabilityFor(ResourceLocation gameId) {
        if (!isModInstalled()) return CapabilityState.ABSENT;
        if (!isConfigEnabled()) return CapabilityState.DISABLED;
        var res = TableTopCraftBinding.live();
        if (res.status() == TableTopCraftBinding.Status.ABSENT) return CapabilityState.ABSENT;

        boolean runtimeMixinsActive = !"unloaded".equals(TtcGuardRegistry.hookDecision());
        if (CHESS_ID.equals(gameId)) {
            CapabilityState bind = res.chessBindingState();
            if (bind != CapabilityState.OPERATIONAL && bind != CapabilityState.PARTIAL) return bind;
            if (runtimeMixinsActive && !TtcGuardRegistry.hasChessMutationAuthority()) {
                return CapabilityState.INCOMPATIBLE;
            }
            return bind;
        }
        if (C4_ID.equals(gameId)) {
            CapabilityState bind = res.connectFourBindingState();
            if (bind != CapabilityState.OPERATIONAL) return bind;
            if (runtimeMixinsActive && !TtcGuardRegistry.hasConnectFourMutationAuthority()) {
                return CapabilityState.INCOMPATIBLE;
            }
            return CapabilityState.OPERATIONAL;
        }
        if (TTT_ID.equals(gameId)) {
            // Tic-Tac-Toe mutates directly inside TicTacToeBlock#use (no native TTC packet),
            // which is intercepted on both sides by Forge RightClickBlock.
            return res.ticTacToeBindingState();
        }
        return CapabilityState.ABSENT;
    }

    public CapabilityState timerCapability() {
        if (!isModInstalled()) return CapabilityState.ABSENT;
        if (!isConfigEnabled()) return CapabilityState.DISABLED;
        try {
            if (!ActivitiesConfig.COMMON.enableManagedChessClocks.get()) return CapabilityState.DISABLED;
        } catch (IllegalStateException ignored) {
        }
        var res = TableTopCraftBinding.live();
        CapabilityState bind = res.timerBindingState();
        if (bind != CapabilityState.OPERATIONAL) return bind;
        boolean runtimeMixinsActive = !"unloaded".equals(TtcGuardRegistry.hookDecision());
        if (runtimeMixinsActive && !TtcGuardRegistry.hasTimerMutationAuthority()) {
            return CapabilityState.PARTIAL;
        }
        return CapabilityState.OPERATIONAL;
    }

    public String diagnosticSummary() {
        String ver = TtcGuardRegistry.detectedModVersion();
        if (ver.isBlank() && isModInstalled()) ver = "detected";
        return "v=" + (ver.isBlank() ? "absent" : ver)
                + " chess=" + capabilityFor(CHESS_ID)
                + " c4=" + capabilityFor(C4_ID)
                + " ttt=" + capabilityFor(TTT_ID)
                + " timer=" + timerCapability()
                + " hooks=" + TtcGuardRegistry.hookDecision();
    }

    @Override
    public Optional<ResourceLocation> detectBoardGame(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos) || !isConfigEnabled()) return Optional.empty();
        var r = TableTopCraftBinding.live();
        if (r.status() == TableTopCraftBinding.Status.ABSENT) return Optional.empty();
        BlockState state = level.getBlockState(pos);
        Class<?> figureCls = r.cls(TableTopCraftBinding.FIGURE_BLOCK_CLASS);
        if (figureCls != null && figureCls.isInstance(state.getBlock())) {
            return Optional.empty(); // Explicitly exclude decorative ChessPieceFigureBlock
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return Optional.empty();
        Class<?> chessCls = r.cls(TableTopCraftBinding.CHESS_BE_CLASS);
        if (chessCls != null && chessCls.isInstance(be)) return Optional.of(CHESS_ID);
        Class<?> c4Cls = r.cls(TableTopCraftBinding.C4_BE_CLASS);
        if (c4Cls != null && c4Cls.isInstance(be)) return Optional.of(C4_ID);
        Class<?> tttCls = r.cls(TableTopCraftBinding.TTT_BE_CLASS);
        if (tttCls != null && tttCls.isInstance(be)) return Optional.of(TTT_ID);
        return Optional.empty();
    }

    @Override
    public Optional<String> boardFingerprint(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos)) return Optional.empty();
        BlockState state = level.getBlockState(pos);
        ResourceLocation key = ForgeRegistries.BLOCKS.getKey(state.getBlock());
        Direction facing = extractHorizontalFacing(state);
        return Optional.of((key == null ? state.getBlock().getDescriptionId() : key.toString()) + "|" + facing.getName());
    }

    public static Direction extractHorizontalFacing(BlockState state) {
        if (state == null) return Direction.NORTH;
        if (state.hasProperty(HorizontalDirectionalBlock.FACING)) {
            return TableTopCraftGeometry.normalizeHorizontal(state.getValue(HorizontalDirectionalBlock.FACING));
        }
        for (var prop : state.getProperties()) {
            if ("facing".equals(prop.getName()) && state.getValue(prop) instanceof Direction d) {
                return TableTopCraftGeometry.normalizeHorizontal(d);
            }
        }
        return Direction.NORTH;
    }

    @Override
    public boolean isBoardBusy(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        if (!CHESS_ID.equals(gameId)) return false;
        return isBoardAnimationOrPromoBusy(level, pos);
    }

    @Override
    public boolean isBoardAnimationTimerActive(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        if (!CHESS_ID.equals(gameId)) return false;
        return isBoardAnimationTimerActive(level, pos);
    }

    /** True only while TTC's {@code doingAnimationTimer > 0L} (ignores latched {@code waitingForPromotion}, MA-012). */
    public boolean isBoardAnimationTimerActive(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos) || !isConfigEnabled()) return false;
        var r = TableTopCraftBinding.live();
        if (!r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_CORE)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        Class<?> chessCls = r.cls(TableTopCraftBinding.CHESS_BE_CLASS);
        if (be == null || chessCls == null || !chessCls.isInstance(be)) return false;
        try {
            long timer = (long) r.handle(TableTopCraftBinding.CHESS_ANIM_TIMER_GET).invoke(be);
            return timer > 0L;
        } catch (Throwable t) {
            LOG.debug("Failed to inspect TTC chess animation timer at {}", pos, t);
            return false;
        }
    }

    public boolean isWaitingForPromotion(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos) || !isConfigEnabled()) return false;
        var r = TableTopCraftBinding.live();
        if (!r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_CORE)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        Class<?> chessCls = r.cls(TableTopCraftBinding.CHESS_BE_CLASS);
        if (be == null || chessCls == null || !chessCls.isInstance(be)) return false;
        try {
            return (boolean) r.handle(TableTopCraftBinding.CHESS_GET_WAIT_PROMO).invoke(be);
        } catch (Throwable t) {
            LOG.debug("Failed to inspect TTC chess promotion latch at {}", pos, t);
            return false;
        }
    }

    public boolean isBoardAnimationOrPromoBusy(ServerLevel level, BlockPos pos) {
        return isBoardAnimationTimerActive(level, pos) || isWaitingForPromotion(level, pos);
    }

    @Override
    public Optional<String> readBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        if (level == null || pos == null || !level.isLoaded(pos) || !isConfigEnabled()) return Optional.empty();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return Optional.empty();
        var r = TableTopCraftBinding.live();
        try {
            if (CHESS_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.CHESS_BE_CLASS, be)
                    && r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_CORE)) {
                Object board = r.handle(TableTopCraftBinding.CHESS_GET_BOARD).invoke(be);
                if (board != null) {
                    return Optional.ofNullable((String) r.handle(TableTopCraftBinding.FEN_CREATE_FEN).invoke(board));
                }
            } else if (C4_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.C4_BE_CLASS, be)
                    && r.isFeatureBound(TableTopCraftBinding.Feature.CONNECT_FOUR)) {
                String[] cols = (String[]) r.handle(TableTopCraftBinding.C4_GET_COLUMNS).invoke(be);
                if (cols != null && cols.length == 7) {
                    return Optional.of(String.join("/", cols));
                }
            } else if (TTT_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.TTT_BE_CLASS, be)
                    && r.isFeatureBound(TableTopCraftBinding.Feature.TIC_TAC_TOE)) {
                return Optional.ofNullable((String) r.handle(TableTopCraftBinding.TTT_GET_GAME).invoke(be));
            }
        } catch (Throwable t) {
            LOG.warn("Failed to read TTC {} board state at {}: {}", gameId, pos, t.toString());
        }
        return Optional.empty();
    }

    @Override
    public MoveApplyResult applyTypedMove(ServerLevel level, BlockPos pos, MoveCommand cmd) {
        if (level == null || pos == null || cmd == null || !level.isLoaded(pos)) {
            return MoveApplyResult.failed("board_unloaded");
        }
        if (!supportsManagedGame(cmd.gameId())) {
            return MoveApplyResult.failed("bridge_capability_" + capabilityFor(cmd.gameId()).name().toLowerCase());
        }
        if (CHESS_ID.equals(cmd.gameId())) {
            return applyTypedChessMove(level, pos, cmd);
        }
        if (C4_ID.equals(cmd.gameId())) {
            return applyTypedConnectFourMove(level, pos, cmd);
        }
        if (TTT_ID.equals(cmd.gameId())) {
            return applyTypedTicTacToeMove(level, pos, cmd);
        }
        return MoveApplyResult.failed("unsupported_game");
    }

    private MoveApplyResult applyTypedChessMove(ServerLevel level, BlockPos pos, MoveCommand cmd) {
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        if (!isInstance(r, TableTopCraftBinding.CHESS_BE_CLASS, be)) {
            return MoveApplyResult.failed("missing_chess_block_entity");
        }
        BlockState blockState = level.getBlockState(pos);
        try {
            // Clear selection & never set promotionPlayerUUID so native promotion popups cannot hijack managed games.
            r.handle(TableTopCraftBinding.CHESS_SET_HUMAN_PIECE).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_SET_SOURCE_TILE).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_SET_DEST_TILE).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_SET_PROMO_UUID).invoke(be, (Object) null);

            if (r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_NATIVE_MOVE)) {
                Object board = r.handle(TableTopCraftBinding.CHESS_GET_BOARD).invoke(be);
                Object move = board == null ? null : r.handle(TableTopCraftBinding.MOVE_FACTORY_CREATE)
                        .invoke(board, cmd.fromIdx(), cmd.toIdx());
                Object curPlayer = board == null ? null : r.handle(TableTopCraftBinding.BOARD_CURRENT_PLAYER).invoke(board);
                Object transition = (curPlayer == null || move == null) ? null
                        : r.handle(TableTopCraftBinding.PLAYER_MAKE_MOVE).invoke(curPlayer, move);
                Object moveStatus = transition == null ? null : r.handle(TableTopCraftBinding.TRANSITION_STATUS).invoke(transition);
                boolean nativeDone = moveStatus != null && (boolean) r.handle(TableTopCraftBinding.MOVE_STATUS_IS_DONE).invoke(moveStatus);

                if (nativeDone) {
                    Object transitionBoard = r.handle(TableTopCraftBinding.TRANSITION_BOARD).invoke(transition);
                    String nativePostFen = (String) r.handle(TableTopCraftBinding.FEN_CREATE_FEN).invoke(transitionBoard);
                    boolean nativePromo = (boolean) r.handle(TableTopCraftBinding.MOVE_IS_PROMO).invoke(move);

                    // Verify native result matches expected placement (for non-promo, or before promo piece swap).
                    boolean matchesExpected = nativePromo
                            || placementAndSideMatch(nativePostFen, cmd.expectedPostState());

                    if (matchesExpected) {
                        boolean playAnim = (boolean) r.handle(TableTopCraftBinding.CHESS_GET_PLAY_ANIM).invoke(be)
                                && r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_ANIMATION);
                        if (playAnim) {
                            long durationMs = computeTtcChessAnimationDurationMs(r, move);
                            r.handle(TableTopCraftBinding.CHESS_MOVE_SET).invoke(be, move);
                            r.handle(TableTopCraftBinding.CHESS_TRANSITION_SET).invoke(be, transition);
                            r.handle(TableTopCraftBinding.CHESS_PLAYED_PARTICLES_SET).invoke(be, false);
                            r.handle(TableTopCraftBinding.CHESS_ANIM_TIMER_SET).invoke(be, System.currentTimeMillis() + durationMs);
                            be.setChanged();
                            level.sendBlockUpdated(pos, blockState, blockState, 2);
                            r.handle(TableTopCraftBinding.NET_CHESS_ANIM_MOVE)
                                    .invoke(level, pos, (byte) 2, (byte) cmd.fromIdx(), (byte) cmd.toIdx());
                            fireChessAdvancementsIfHuman(r, cmd);
                            return MoveApplyResult.animated(durationMs);
                        } else {
                            r.handle(TableTopCraftBinding.CHESS_SET_BOARD).invoke(be, transitionBoard);
                            Object moveLog = r.handle(TableTopCraftBinding.CHESS_GET_MOVE_LOG).invoke(be);
                            if (moveLog != null) {
                                r.handle(TableTopCraftBinding.MOVE_LOG_ADD).invoke(moveLog, move);
                            }
                            r.handle(TableTopCraftBinding.CHESS_ANIM_TIMER_SET).invoke(be, 0L);
                            r.handle(TableTopCraftBinding.CHESS_MOVE_SET).invoke(be, (Object) null);
                            r.handle(TableTopCraftBinding.CHESS_TRANSITION_SET).invoke(be, (Object) null);

                            if (nativePromo && cmd.promotionChar() != '\0') {
                                r.handle(TableTopCraftBinding.CHESS_SET_WAIT_PROMO).invoke(be, true);
                                r.handle(TableTopCraftBinding.CHESS_SET_PROMO_COORD).invoke(be, (byte) cmd.toIdx());
                                MoveApplyResult promoRes = completePendingPromotion(level, pos, cmd.promotionChar(),
                                        cmd.expectedPostState(), cmd.whiteCastled(), cmd.blackCastled(),
                                        cmd.checkmate(), cmd.humanActor());
                                if (promoRes.applied()) {
                                    fireChessAdvancementsIfHuman(r, cmd);
                                }
                                return promoRes;
                            }

                            r.handle(TableTopCraftBinding.CHESS_SET_WAIT_PROMO).invoke(be, false);
                            r.handle(TableTopCraftBinding.CHESS_SET_PROMO_COORD).invoke(be, (byte) -1);
                            if (cmd.capture() && (boolean) r.handle(TableTopCraftBinding.CHESS_GET_PARTICLES).invoke(be)
                                    && r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_ANIMATION)) {
                                boolean movedBlack = cmd.expectedPostState() != null && cmd.expectedPostState().contains(" w ");
                                r.handle(TableTopCraftBinding.NET_CHESS_PARTICLES)
                                        .invoke(level, pos, (byte) cmd.toIdx(), movedBlack, 0.0F, 0.0F, 0.0F);
                            }
                            be.setChanged();
                            level.sendBlockUpdated(pos, blockState, blockState, 2);
                            if (r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_ANIMATION)) {
                                r.handle(TableTopCraftBinding.NET_CHESS_ANIM_1).invoke(level, pos, (byte) 0);
                            }
                            fireChessAdvancementsIfHuman(r, cmd);
                            return MoveApplyResult.immediate(readBoardState(level, pos, CHESS_ID).orElse(""));
                        }
                    }
                    LOG.warn("TTC native chess transition at {} diverged (native={}, expected={}); using verified representation adapter",
                            pos, nativePostFen, cmd.expectedPostState());
                } else {
                    LOG.warn("TTC MoveFactory rejected authoritative chess move {}->{} at {}; using verified representation adapter",
                            cmd.fromIdx(), cmd.toIdx(), pos);
                }
            }

            // Verified narrow representation adapter: preserves move log & board cosmetics while applying exact position.
            boolean rebuilt = rebuildChessBoardInternal(level, pos, be, blockState, cmd.expectedPostState(),
                    cmd.whiteCastled(), cmd.blackCastled(), false);
            if (!rebuilt) {
                return MoveApplyResult.failed("chess_adapter_rebuild_failed");
            }
            fireChessAdvancementsIfHuman(r, cmd);
            return MoveApplyResult.immediate(readBoardState(level, pos, CHESS_ID).orElse(""));
        } catch (Throwable t) {
            LOG.warn("Failed to apply chess move {}->{} at {}: {}", cmd.fromIdx(), cmd.toIdx(), pos, t.toString());
            return MoveApplyResult.failed("chess_apply_exception:" + t.getClass().getSimpleName());
        }
    }

    @Override
    public MoveApplyResult completePendingPromotion(ServerLevel level, BlockPos pos, char promotionChar,
                                                    String expectedPostFen, boolean whiteCastled, boolean blackCastled,
                                                    boolean checkmate, ServerPlayer humanActor) {
        if (level == null || pos == null || !level.isLoaded(pos)) {
            return MoveApplyResult.failed("board_unloaded");
        }
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        if (!isInstance(r, TableTopCraftBinding.CHESS_BE_CLASS, be)) {
            return MoveApplyResult.failed("missing_chess_block_entity");
        }
        BlockState blockState = level.getBlockState(pos);
        char normalized = Character.toLowerCase(promotionChar);
        if (normalized != 'q' && normalized != 'r' && normalized != 'b' && normalized != 'n') {
            normalized = 'q';
        }
        try {
            if (r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_NATIVE_MOVE)) {
                Object board = r.handle(TableTopCraftBinding.CHESS_GET_BOARD).invoke(be);
                byte promoCoord = (byte) r.handle(TableTopCraftBinding.CHESS_GET_PROMO_COORD).invoke(be);
                if (board != null && promoCoord >= 0 && promoCoord < 64) {
                    Object builder = r.handle(TableTopCraftBinding.BUILDER_CTOR).invoke();
                    for (int sq = 0; sq < 64; sq++) {
                        Object tile = r.handle(TableTopCraftBinding.BOARD_GET_TILE).invoke(board, sq);
                        if (!(boolean) r.handle(TableTopCraftBinding.TILE_IS_OCCUPIED).invoke(tile)) continue;
                        Object piece = r.handle(TableTopCraftBinding.TILE_GET_PIECE).invoke(tile);
                        if (sq == promoCoord) {
                            Object color = r.handle(TableTopCraftBinding.PIECE_GET_COLOR).invoke(piece);
                            int piecePos = (int) r.handle(TableTopCraftBinding.PIECE_GET_POS).invoke(piece);
                            Object promoted = switch (normalized) {
                                case 'r' -> r.handle(TableTopCraftBinding.ROOK_CTOR).invoke(color, piecePos);
                                case 'b' -> r.handle(TableTopCraftBinding.BISHOP_CTOR).invoke(color, piecePos);
                                case 'n' -> r.handle(TableTopCraftBinding.KNIGHT_CTOR).invoke(color, piecePos);
                                default -> r.handle(TableTopCraftBinding.QUEEN_CTOR).invoke(color, piecePos);
                            };
                            r.handle(TableTopCraftBinding.BUILDER_SET_PIECE).invoke(builder, promoted);
                        } else {
                            r.handle(TableTopCraftBinding.BUILDER_SET_PIECE).invoke(builder, piece);
                        }
                    }
                    Object curPlayer = r.handle(TableTopCraftBinding.BOARD_CURRENT_PLAYER).invoke(board);
                    Object nextMaker = r.handle(TableTopCraftBinding.PLAYER_GET_COLOR).invoke(curPlayer);
                    r.handle(TableTopCraftBinding.BUILDER_SET_MAKER).invoke(builder, nextMaker);
                    Object newBoard = r.handle(TableTopCraftBinding.BUILDER_BUILD).invoke(builder);
                    r.handle(TableTopCraftBinding.CHESS_SET_BOARD).invoke(be, newBoard);

                    // Update the last moveLog entry once with PawnPromotion(..., "Q"/"R"/"B"/"N").
                    Object moveLog = r.handle(TableTopCraftBinding.CHESS_GET_MOVE_LOG).invoke(be);
                    if (moveLog != null) {
                        @SuppressWarnings("unchecked")
                        List<Object> moves = (List<Object>) r.handle(TableTopCraftBinding.MOVE_LOG_GET_MOVES).invoke(moveLog);
                        if (moves != null && !moves.isEmpty()) {
                            int lastIdx = moves.size() - 1;
                            Object lastMove = moves.get(lastIdx);
                            if (lastMove != null && (boolean) r.handle(TableTopCraftBinding.MOVE_IS_PROMO).invoke(lastMove)) {
                                String letter = String.valueOf(Character.toUpperCase(normalized));
                                Object wrapped = r.handle(TableTopCraftBinding.PAWN_PROMO_CTOR).invoke(lastMove, letter);
                                moves.set(lastIdx, wrapped);
                            }
                        }
                    }
                    r.handle(TableTopCraftBinding.CHESS_SET_WAIT_PROMO).invoke(be, false);
                    r.handle(TableTopCraftBinding.CHESS_SET_PROMO_COORD).invoke(be, (byte) -1);
                    r.handle(TableTopCraftBinding.CHESS_SET_PROMO_UUID).invoke(be, (Object) null);
                    be.setChanged();
                    level.sendBlockUpdated(pos, blockState, blockState, 2);
                    String readback = readBoardState(level, pos, CHESS_ID).orElse("");
                    if (expectedPostFen == null || expectedPostFen.isBlank() || placementAndSideMatch(readback, expectedPostFen)) {
                        if (checkmate && humanActor != null) {
                            fireTrigger(r, TableTopCraftBinding.TRIG_CHECKMATE, humanActor);
                        }
                        return MoveApplyResult.immediate(readback);
                    }
                }
            }
            // Fallback controlled rebuild preserving move log
            boolean rebuilt = rebuildChessBoardInternal(level, pos, be, blockState, expectedPostFen,
                    whiteCastled, blackCastled, false);
            if (!rebuilt) return MoveApplyResult.failed("promo_rebuild_failed");
            if (checkmate && humanActor != null) {
                fireTrigger(r, TableTopCraftBinding.TRIG_CHECKMATE, humanActor);
            }
            return MoveApplyResult.immediate(readBoardState(level, pos, CHESS_ID).orElse(""));
        } catch (Throwable t) {
            LOG.warn("Failed to complete TTC chess promotion at {}: {}", pos, t.toString());
            return MoveApplyResult.failed("promo_exception:" + t.getClass().getSimpleName());
        }
    }

    private MoveApplyResult applyTypedConnectFourMove(ServerLevel level, BlockPos pos, MoveCommand cmd) {
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        if (!isInstance(r, TableTopCraftBinding.C4_BE_CLASS, be)) {
            return MoveApplyResult.failed("missing_c4_block_entity");
        }
        int col = cmd.fromIdx();
        int expectedRow = cmd.toIdx();
        if (col < 0 || col >= ConnectFourMatchState.COLS) {
            return MoveApplyResult.failed("invalid_c4_column");
        }
        BlockState blockState = level.getBlockState(pos);
        try {
            int beforePieces = (int) r.handle(TableTopCraftBinding.C4_TOTAL_PIECES).invoke(be);
            r.handle(TableTopCraftBinding.C4_ADD_PIECE).invoke(be, (byte) col);
            int afterPieces = (int) r.handle(TableTopCraftBinding.C4_TOTAL_PIECES).invoke(be);
            String[] cols = (String[]) r.handle(TableTopCraftBinding.C4_GET_COLUMNS).invoke(be);
            if (afterPieces != beforePieces + 1 || cols == null || cols.length != 7) {
                return MoveApplyResult.failed("c4_readback_count_mismatch");
            }
            String readback = String.join("/", cols);
            if (cmd.expectedPostState() != null && !cmd.expectedPostState().isBlank()
                    && !cmd.expectedPostState().equals(readback)) {
                return MoveApplyResult.failed("c4_readback_state_mismatch");
            }
            be.setChanged();
            level.sendBlockUpdated(pos, blockState, blockState, 2);
            int landingRow = expectedRow >= 0 && expectedRow < ConnectFourMatchState.ROWS
                    ? expectedRow : highestOccupiedRow(cols[col]);
            if (landingRow >= 0) {
                // Exact TTC 6.1.2 animation index: 6 * column + landingRow (slash separators excluded).
                int animIdx = col * ConnectFourMatchState.ROWS + landingRow;
                r.handle(TableTopCraftBinding.NET_C4_ANIM).invoke(level, pos, (byte) animIdx);
            }
            if (cmd.victory() && cmd.humanActor() != null) {
                fireTrigger(r, TableTopCraftBinding.TRIG_C4_WIN, cmd.humanActor());
            }
            return MoveApplyResult.immediate(readback);
        } catch (Throwable t) {
            LOG.warn("Failed to apply Connect Four drop col={} at {}: {}", col, pos, t.toString());
            return MoveApplyResult.failed("c4_apply_exception:" + t.getClass().getSimpleName());
        }
    }

    /**
     * Controlled Connect Four restore from an exact ordered drop history (NEVER color-grouping).
     */
    public boolean replayConnectFourDrops(ServerLevel level, BlockPos pos, List<Integer> dropSequence, String expectedState) {
        if (level == null || pos == null || !level.isLoaded(pos) || dropSequence == null) return false;
        var r = TableTopCraftBinding.live();
        if (!r.isFeatureBound(TableTopCraftBinding.Feature.CONNECT_FOUR)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (!isInstance(r, TableTopCraftBinding.C4_BE_CLASS, be)) return false;
        BlockState blockState = level.getBlockState(pos);
        try {
            r.handle(TableTopCraftBinding.C4_RESET).invoke(be);
            for (int col : dropSequence) {
                if (col < 0 || col >= ConnectFourMatchState.COLS) return false;
                r.handle(TableTopCraftBinding.C4_ADD_PIECE).invoke(be, (byte) col);
            }
            String[] cols = (String[]) r.handle(TableTopCraftBinding.C4_GET_COLUMNS).invoke(be);
            String actual = cols == null ? "" : String.join("/", cols);
            if (expectedState != null && !expectedState.isBlank() && !expectedState.equals(actual)) {
                return false;
            }
            be.setChanged();
            level.sendBlockUpdated(pos, blockState, blockState, 2);
            return true;
        } catch (Throwable t) {
            LOG.warn("Failed to replay Connect Four drops at {}: {}", pos, t.toString());
            return false;
        }
    }

    private MoveApplyResult applyTypedTicTacToeMove(ServerLevel level, BlockPos pos, MoveCommand cmd) {
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        if (!isInstance(r, TableTopCraftBinding.TTT_BE_CLASS, be)) {
            return MoveApplyResult.failed("missing_ttt_block_entity");
        }
        int cell = cmd.fromIdx();
        if (cell < 0 || cell >= 9 || cmd.expectedPostState() == null) {
            return MoveApplyResult.failed("invalid_ttt_move");
        }
        BlockState blockState = level.getBlockState(pos);
        try {
            r.handle(TableTopCraftBinding.TTT_SET_GAME).invoke(be, cmd.expectedPostState());
            // Animate ONLY the newly placed cell; retain all prior cell frames and custom marker colors.
            r.handle(TableTopCraftBinding.TTT_SET_FRAME_AT).invoke(be, 0, cell);
            be.setChanged();
            level.sendBlockUpdated(pos, blockState, blockState, 2);
            String readback = (String) r.handle(TableTopCraftBinding.TTT_GET_GAME).invoke(be);
            if (!cmd.expectedPostState().equals(readback)) {
                return MoveApplyResult.failed("ttt_readback_mismatch");
            }
            return MoveApplyResult.immediate(readback);
        } catch (Throwable t) {
            LOG.warn("Failed to apply Tic-Tac-Toe move cell={} at {}: {}", cell, pos, t.toString());
            return MoveApplyResult.failed("ttt_apply_exception:" + t.getClass().getSimpleName());
        }
    }

    @Override
    public void applyChessSelectionHighlight(ServerLevel level, BlockPos pos, int sourceSquare) {
        if (level == null || pos == null || !level.isLoaded(pos) || !isConfigEnabled()) return;
        var r = TableTopCraftBinding.live();
        if (!r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_CORE)
                || !r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_NATIVE_MOVE)) {
            return;
        }
        BlockEntity be = level.getBlockEntity(pos);
        if (!isInstance(r, TableTopCraftBinding.CHESS_BE_CLASS, be)) return;
        BlockState state = level.getBlockState(pos);
        try {
            if (sourceSquare < 0 || sourceSquare >= 64) {
                r.handle(TableTopCraftBinding.CHESS_SET_SOURCE_TILE).invoke(be, (Object) null);
                r.handle(TableTopCraftBinding.CHESS_SET_HUMAN_PIECE).invoke(be, (Object) null);
            } else {
                Object board = r.handle(TableTopCraftBinding.CHESS_GET_BOARD).invoke(be);
                if (board == null) return;
                Object tile = r.handle(TableTopCraftBinding.BOARD_GET_TILE).invoke(board, sourceSquare);
                boolean occ = tile != null && (boolean) r.handle(TableTopCraftBinding.TILE_IS_OCCUPIED).invoke(tile);
                if (!occ) {
                    r.handle(TableTopCraftBinding.CHESS_SET_SOURCE_TILE).invoke(be, (Object) null);
                    r.handle(TableTopCraftBinding.CHESS_SET_HUMAN_PIECE).invoke(be, (Object) null);
                } else {
                    Object piece = r.handle(TableTopCraftBinding.TILE_GET_PIECE).invoke(tile);
                    r.handle(TableTopCraftBinding.CHESS_SET_SOURCE_TILE).invoke(be, tile);
                    r.handle(TableTopCraftBinding.CHESS_SET_HUMAN_PIECE).invoke(be, piece);
                }
            }
            be.setChanged();
            level.sendBlockUpdated(pos, state, state, 2);
        } catch (Throwable t) {
            LOG.debug("Failed to update TTC chess selection highlight at {}: {}", pos, t.toString());
        }
    }

    @Override
    public boolean rebuildChessBoard(ServerLevel level, BlockPos pos, String fen,
                                     boolean whiteCastled, boolean blackCastled) {
        if (level == null || pos == null || !level.isLoaded(pos) || fen == null) return false;
        var r = TableTopCraftBinding.live();
        if (!r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_CORE)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        if (!isInstance(r, TableTopCraftBinding.CHESS_BE_CLASS, be)) return false;
        return rebuildChessBoardInternal(level, pos, be, level.getBlockState(pos), fen, whiteCastled, blackCastled, true);
    }

    private boolean rebuildChessBoardInternal(ServerLevel level, BlockPos pos, BlockEntity be, BlockState blockState,
                                              String fen, boolean whiteCastled, boolean blackCastled, boolean clearLog) {
        var r = TableTopCraftBinding.live();
        try {
            boolean valid = (boolean) r.handle(TableTopCraftBinding.FEN_IS_VALID).invoke(fen);
            if (!valid) return false;
            String firstMoves = computeFirstMoveSquaresString(fen);
            Object board = r.isPresent(TableTopCraftBinding.FEN_CREATE_GAME_4)
                    ? r.handle(TableTopCraftBinding.FEN_CREATE_GAME_4).invoke(fen, firstMoves, whiteCastled, blackCastled)
                    : r.handle(TableTopCraftBinding.FEN_CREATE_GAME).invoke(fen);
            if (board == null) return false;
            r.handle(TableTopCraftBinding.CHESS_SET_BOARD).invoke(be, board);
            if (clearLog) {
                Object log = r.handle(TableTopCraftBinding.CHESS_GET_MOVE_LOG).invoke(be);
                if (log != null) r.handle(TableTopCraftBinding.MOVE_LOG_CLEAR).invoke(log);
            }
            r.handle(TableTopCraftBinding.CHESS_SET_HUMAN_PIECE).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_SET_SOURCE_TILE).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_SET_DEST_TILE).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_SET_WAIT_PROMO).invoke(be, false);
            r.handle(TableTopCraftBinding.CHESS_SET_PROMO_COORD).invoke(be, (byte) -1);
            r.handle(TableTopCraftBinding.CHESS_SET_PROMO_UUID).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_ANIM_TIMER_SET).invoke(be, 0L);
            r.handle(TableTopCraftBinding.CHESS_MOVE_SET).invoke(be, (Object) null);
            r.handle(TableTopCraftBinding.CHESS_TRANSITION_SET).invoke(be, (Object) null);
            be.setChanged();
            level.sendBlockUpdated(pos, blockState, blockState, 2);
            if (r.isFeatureBound(TableTopCraftBinding.Feature.CHESS_ANIMATION)) {
                r.handle(TableTopCraftBinding.NET_CHESS_ANIM_1).invoke(level, pos, (byte) 0);
            }
            return true;
        } catch (Throwable t) {
            LOG.warn("Failed to rebuild TTC chess board at {}: {}", pos, t.toString());
            return false;
        }
    }

    /**
     * Legacy snapshot write preserved strictly for controlled recovery and third-party callers.
     * For Connect Four, ONLY writes when a proven legal drop sequence exists (never invents
     * color-interleaved stacks!).
     */
    @Override
    public boolean writeBoardState(ServerLevel level, BlockPos pos, ResourceLocation gameId,
                                   String stateString, int fromIdx, int toIdx, boolean capture) {
        if (level == null || pos == null || !level.isLoaded(pos) || stateString == null || !isConfigEnabled()) {
            return false;
        }
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return false;
        BlockState blockState = level.getBlockState(pos);
        try {
            if (CHESS_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.CHESS_BE_CLASS, be)) {
                return rebuildChessBoardInternal(level, pos, be, blockState, stateString, false, false, true);
            }
            if (C4_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.C4_BE_CLASS, be)) {
                Optional<List<Integer>> seq = ConnectFourMatchState.findLegalDropSequence(stateString, 50_000);
                if (seq.isEmpty()) return false;
                return replayConnectFourDrops(level, pos, seq.get(), stateString);
            }
            if (TTT_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.TTT_BE_CLASS, be)) {
                r.handle(TableTopCraftBinding.TTT_SET_GAME).invoke(be, stateString);
                be.setChanged();
                level.sendBlockUpdated(pos, blockState, blockState, 2);
                return true;
            }
        } catch (Throwable t) {
            LOG.warn("Failed legacy writeBoardState({}, {}) at {}: {}", gameId, stateString, pos, t.toString());
        }
        return false;
    }

    @Override
    public void resetBoard(ServerLevel level, BlockPos pos, ResourceLocation gameId) {
        if (level == null || pos == null || !level.isLoaded(pos) || !isConfigEnabled()) return;
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        if (be == null) return;
        BlockState blockState = level.getBlockState(pos);
        try {
            if (CHESS_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.CHESS_BE_CLASS, be)) {
                rebuildChessBoardInternal(level, pos, be, blockState, ChessPosition.START_FEN, false, false, true);
            } else if (C4_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.C4_BE_CLASS, be)) {
                r.handle(TableTopCraftBinding.C4_RESET).invoke(be);
                be.setChanged();
                level.sendBlockUpdated(pos, blockState, blockState, 2);
            } else if (TTT_ID.equals(gameId) && isInstance(r, TableTopCraftBinding.TTT_BE_CLASS, be)) {
                r.handle(TableTopCraftBinding.TTT_SET_GAME).invoke(be, "---/---/---");
                r.handle(TableTopCraftBinding.TTT_RESET_FRAMES).invoke(be);
                be.setChanged();
                level.sendBlockUpdated(pos, blockState, blockState, 2);
            }
        } catch (Throwable t) {
            LOG.warn("Failed to reset TTC {} board at {}: {}", gameId, pos, t.toString());
        }
    }

    // --- Optional Paired Chess Timer Support ---

    @Override
    public boolean detectClock(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null || !level.isLoaded(pos) || !isConfigEnabled()) return false;
        var r = TableTopCraftBinding.live();
        if (!r.isFeatureBound(TableTopCraftBinding.Feature.TIMER)) return false;
        BlockEntity be = level.getBlockEntity(pos);
        return isInstance(r, TableTopCraftBinding.TIMER_BE_CLASS, be);
    }

    @Override
    public Optional<ClockSnapshot> readClock(ServerLevel level, BlockPos pos) {
        if (!detectClock(level, pos)) return Optional.empty();
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        BlockState state = level.getBlockState(pos);
        try {
            long left = (long) r.handle(TableTopCraftBinding.TIMER_GET_LEFT).invoke(be);
            long right = (long) r.handle(TableTopCraftBinding.TIMER_GET_RIGHT).invoke(be);
            String pressed = "NONE";
            Object propObj = r.handle(TableTopCraftBinding.TIMER_PRESSED_PROP).invoke();
            if (propObj instanceof EnumProperty<?> ep && state.hasProperty(ep)) {
                pressed = state.getValue(ep).name();
            }
            Direction facing = extractHorizontalFacing(state);
            return Optional.of(new ClockSnapshot(left, right, pressed, facing.getName()));
        } catch (Throwable t) {
            LOG.debug("Failed to read TTC chess clock at {}: {}", pos, t.toString());
            return Optional.empty();
        }
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    public boolean writeClock(ServerLevel level, BlockPos pos, ClockSyncCommand command) {
        if (command == null || !detectClock(level, pos)) return false;
        var r = TableTopCraftBinding.live();
        BlockEntity be = level.getBlockEntity(pos);
        BlockState state = level.getBlockState(pos);
        try {
            long targetLeft = Math.max(0L, Math.min(35_999_000L, command.leftTimeMs()));
            long targetRight = Math.max(0L, Math.min(35_999_000L, command.rightTimeMs()));
            long curLeft = (long) r.handle(TableTopCraftBinding.TIMER_GET_LEFT).invoke(be);
            long curRight = (long) r.handle(TableTopCraftBinding.TIMER_GET_RIGHT).invoke(be);
            if (targetLeft != curLeft) {
                r.handle(TableTopCraftBinding.TIMER_MOD_LEFT).invoke(be, targetLeft - curLeft);
            }
            if (targetRight != curRight) {
                r.handle(TableTopCraftBinding.TIMER_MOD_RIGHT).invoke(be, targetRight - curRight);
            }
            long nowMs = System.currentTimeMillis();
            r.handle(TableTopCraftBinding.TIMER_LEFT_CACHE_SET).invoke(be, nowMs + 1000L);
            r.handle(TableTopCraftBinding.TIMER_RIGHT_CACHE_SET).invoke(be, nowMs + 1000L);
            r.handle(TableTopCraftBinding.TIMER_LAST_SWITCH_SET).invoke(be, nowMs);

            BlockState updatedState = state;
            Object propObj = r.handle(TableTopCraftBinding.TIMER_PRESSED_PROP).invoke();
            if (propObj instanceof EnumProperty ep && state.hasProperty(ep)) {
                String desiredName = command.flagFall() ? "NONE"
                        : (command.pressedButton() == null ? "NONE" : command.pressedButton().toUpperCase());
                updatedState = setEnumPropertyByName(state, ep, desiredName);
                if (updatedState != state) {
                    level.setBlock(pos, updatedState, 3);
                }
            }

            be.setChanged();
            level.sendBlockUpdated(pos, updatedState, updatedState, 2);

            if (command.flagFall()) {
                level.updateNeighborsAt(pos, updatedState.getBlock());
                r.handle(TableTopCraftBinding.NET_TIMER_SOUND).invoke(level, pos, (byte) 1);
            }
            return true;
        } catch (Throwable t) {
            LOG.warn("Failed to sync TTC chess clock at {}: {}", pos, t.toString());
            return false;
        }
    }

    @Override
    public void syncTurnTimer(ServerLevel level, BlockPos pos, UUID activeMatchId, boolean whiteTurn) {
        if (!detectClock(level, pos)) return;
        readClock(level, pos).ifPresent(snap -> {
            String button = whiteTurn ? "RIGHT" : "LEFT";
            writeClock(level, pos, new ClockSyncCommand(snap.leftTimeMs(), snap.rightTimeMs(), button, false));
        });
    }

    // --- Helpers ---

    /**
     * Builds the TTC {@code firstMoves} coordinate string (e.g. {@code "0/4/7/8/9/.../63/"}) from an
     * authoritative FEN so controlled rebuilds NEVER illegally restore castling rights for rooks/kings
     * that have already moved and returned to their starting square.
     */
    public static String computeFirstMoveSquaresString(String fen) {
        ChessPosition pos;
        try {
            pos = ChessPosition.fromFen(fen);
        } catch (IllegalArgumentException ex) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int rights = pos.castlingRights();
        // Black pieces on rank 8 (0..7)
        if ((rights & ChessPosition.CASTLE_BQ) != 0 && pos.pieceAt(0) == ChessPosition.BR) {
            sb.append(0).append('/');
        }
        if ((rights & (ChessPosition.CASTLE_BK | ChessPosition.CASTLE_BQ)) != 0
                && pos.pieceAt(4) == ChessPosition.BK) {
            sb.append(4).append('/');
        }
        if ((rights & ChessPosition.CASTLE_BK) != 0 && pos.pieceAt(7) == ChessPosition.BR) {
            sb.append(7).append('/');
        }
        // Black pawns on rank 7 (8..15)
        for (int sq = 8; sq < 16; sq++) {
            if (pos.pieceAt(sq) == ChessPosition.BP) {
                sb.append(sq).append('/');
            }
        }
        // White pawns on rank 2 (48..55)
        for (int sq = 48; sq < 56; sq++) {
            if (pos.pieceAt(sq) == ChessPosition.WP) {
                sb.append(sq).append('/');
            }
        }
        // White pieces on rank 1 (56..63)
        if ((rights & ChessPosition.CASTLE_WQ) != 0 && pos.pieceAt(56) == ChessPosition.WR) {
            sb.append(56).append('/');
        }
        if ((rights & (ChessPosition.CASTLE_WK | ChessPosition.CASTLE_WQ)) != 0
                && pos.pieceAt(60) == ChessPosition.WK) {
            sb.append(60).append('/');
        }
        if ((rights & ChessPosition.CASTLE_WK) != 0 && pos.pieceAt(63) == ChessPosition.WR) {
            sb.append(63).append('/');
        }
        return sb.toString();
    }

    private static <T extends Enum<T> & net.minecraft.util.StringRepresentable> BlockState setEnumPropertyByName(
            BlockState state, EnumProperty<T> prop, String enumName) {
        T target = Enum.valueOf(prop.getValueClass(), enumName);
        if (state.getValue(prop).equals(target)) {
            return state;
        }
        return state.setValue(prop, target);
    }

    private static long computeTtcChessAnimationDurationMs(TableTopCraftBinding.Resolution r, Object move) {
        try {
            Object movedPiece = r.handle(TableTopCraftBinding.MOVE_GET_PIECE).invoke(move);
            Object pieceType = movedPiece == null ? null : r.handle(TableTopCraftBinding.PIECE_GET_TYPE).invoke(movedPiece);
            String typeName = pieceType == null ? "" : pieceType.toString();
            int from = (int) r.handle(TableTopCraftBinding.MOVE_GET_CURRENT).invoke(move);
            int to = (int) r.handle(TableTopCraftBinding.MOVE_GET_DEST).invoke(move);
            int df = Math.abs((from % 8) - (to % 8));
            int dr = Math.abs((from / 8) - (to / 8));
            int chebyshev = Math.max(df, dr);
            if ("K".equals(typeName) || "P".equals(typeName)) {
                return chebyshev == 1 ? 750L : 1000L;
            }
            if ("R".equals(typeName) || "B".equals(typeName) || "Q".equals(typeName)) {
                if (chebyshev == 1) return 750L;
                if (chebyshev >= 4) return 1250L;
            }
        } catch (Throwable ignored) {
        }
        return 1000L;
    }

    private static void fireChessAdvancementsIfHuman(TableTopCraftBinding.Resolution r, MoveCommand cmd) {
        ServerPlayer human = cmd.humanActor();
        if (human == null || !r.isFeatureBound(TableTopCraftBinding.Feature.TRIGGERS)) return;
        fireTrigger(r, TableTopCraftBinding.TRIG_CHESS_MOVE, human);
        if (cmd.enPassant()) {
            fireTrigger(r, TableTopCraftBinding.TRIG_EN_PASSANT, human);
        }
        if (cmd.checkmate()) {
            fireTrigger(r, TableTopCraftBinding.TRIG_CHECKMATE, human);
        }
    }

    private static void fireTrigger(TableTopCraftBinding.Resolution r, TableTopCraftBinding.Member triggerField, ServerPlayer player) {
        try {
            Object trigger = r.handle(triggerField).invoke();
            if (trigger != null) {
                r.handle(TableTopCraftBinding.BASE_TRIGGER_FIRE).invoke(trigger, player);
            }
        } catch (Throwable t) {
            LOG.debug("Skipped TTC advancement trigger {}: {}", triggerField, t.toString());
        }
    }

    private static boolean placementAndSideMatch(String fenA, String fenB) {
        if (fenA == null || fenB == null) return false;
        String[] a = fenA.trim().split("\\s+");
        String[] b = fenB.trim().split("\\s+");
        return a.length >= 2 && b.length >= 2 && a[0].equals(b[0]) && a[1].equals(b[1]);
    }

    private static int highestOccupiedRow(String colStr) {
        if (colStr == null) return -1;
        for (int r = Math.min(5, colStr.length() - 1); r >= 0; r--) {
            char c = colStr.charAt(r);
            if (c == 'g' || c == 'i') return r;
        }
        return -1;
    }

    private static boolean isInstance(TableTopCraftBinding.Resolution r, TableTopCraftBinding.Member clsMember, Object obj) {
        if (obj == null) return false;
        Class<?> c = r.cls(clsMember);
        return c != null && c.isInstance(obj);
    }
}
