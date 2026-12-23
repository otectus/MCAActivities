package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.api.TabletopBoardBridge;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zero-static-linkage reflective binding for Table Top Craft (Forge 1.20.1).
 *
 * <p>Resolves every class, constructor, method, and field by exact descriptor (primitive types,
 * overloads, and return types) using dotted class names so standalone builds without TTC link
 * cleanly and {@code NoMcaStaticLinkTest} sees zero slash-formatted TTC references.
 *
 * <p>Each feature group (Chess, Chess native transitions, Chess animations, Connect Four,
 * Tic-Tac-Toe, Chess Timer, and Advancement Triggers) is probed independently so missing timer
 * or animation hooks never disable untimed board play.
 */
public final class TableTopCraftBinding {
    private static final String C_CHESS_BE = "andrews.table_top_craft.block_entities.ChessBlockEntity";
    private static final String C_C4_BE = "andrews.table_top_craft.block_entities.ConnectFourBlockEntity";
    private static final String C_TTT_BE = "andrews.table_top_craft.block_entities.TicTacToeBlockEntity";
    private static final String C_TIMER_BE = "andrews.table_top_craft.block_entities.ChessTimerBlockEntity";
    private static final String C_TIMER_BLOCK = "andrews.table_top_craft.objects.blocks.ChessTimerBlock";
    private static final String C_PRESSED_BTN = "andrews.table_top_craft.objects.blocks.ChessTimerBlock$PressedButton";
    private static final String C_CHESS_BLOCK = "andrews.table_top_craft.objects.blocks.ChessBlock";
    private static final String C_C4_BLOCK = "andrews.table_top_craft.objects.blocks.ConnectFourBlock";
    private static final String C_TTT_BLOCK = "andrews.table_top_craft.objects.blocks.TicTacToeBlock";
    private static final String C_FIGURE_BLOCK = "andrews.table_top_craft.objects.blocks.ChessPieceFigureBlock";

    private static final String C_BOARD = "andrews.table_top_craft.game_logic.chess.board.Board";
    private static final String C_BOARD_BUILDER = "andrews.table_top_craft.game_logic.chess.board.Board$Builder";
    private static final String C_TILE = "andrews.table_top_craft.game_logic.chess.board.tiles.BaseChessTile";
    private static final String C_PIECE = "andrews.table_top_craft.game_logic.chess.pieces.BasePiece";
    private static final String C_PIECE_TYPE = "andrews.table_top_craft.game_logic.chess.pieces.BasePiece$PieceType";
    private static final String C_QUEEN = "andrews.table_top_craft.game_logic.chess.pieces.QueenPiece";
    private static final String C_ROOK = "andrews.table_top_craft.game_logic.chess.pieces.RookPiece";
    private static final String C_BISHOP = "andrews.table_top_craft.game_logic.chess.pieces.BishopPiece";
    private static final String C_KNIGHT = "andrews.table_top_craft.game_logic.chess.pieces.KnightPiece";
    private static final String C_PIECE_COLOR = "andrews.table_top_craft.game_logic.chess.PieceColor";
    private static final String C_MOVE = "andrews.table_top_craft.game_logic.chess.board.moves.BaseMove";
    private static final String C_MOVE_FACTORY = "andrews.table_top_craft.game_logic.chess.board.moves.MoveFactory";
    private static final String C_PAWN_PROMO = "andrews.table_top_craft.game_logic.chess.board.moves.PawnPromotion";
    private static final String C_PLAYER = "andrews.table_top_craft.game_logic.chess.player.BaseChessPlayer";
    private static final String C_TRANSITION = "andrews.table_top_craft.game_logic.chess.player.MoveTransition";
    private static final String C_MOVE_STATUS = "andrews.table_top_craft.game_logic.chess.player.MoveStatus";
    private static final String C_FEN_UTIL = "andrews.table_top_craft.game_logic.chess.pgn.FenUtil";
    private static final String C_MOVE_LOG = "andrews.table_top_craft.game_logic.chess.board.ChessMoveLog";
    private static final String C_NET_UTIL = "andrews.table_top_craft.util.NetworkUtil";
    private static final String C_TRIGGERS = "andrews.table_top_craft.criteria.TTCCriteriaTriggers";
    private static final String C_BASE_TRIGGER = "andrews.table_top_craft.criteria.criteria_triggers.BaseTrigger";

    private static final String C_LEVEL = "net.minecraft.world.level.Level";
    private static final String C_BLOCK_POS = "net.minecraft.core.BlockPos";
    private static final String C_SERVER_PLAYER = "net.minecraft.server.level.ServerPlayer";
    private static final String C_UUID = "java.util.UUID";
    private static final String C_STRING = "java.lang.String";
    private static final String C_STRING_ARRAY = "[Ljava.lang.String;";
    private static final String C_LIST = "java.util.List";
    private static final String C_ENUM_PROP = "net.minecraft.world.level.block.state.properties.EnumProperty";

    public enum Status { ABSENT, PARTIAL, BOUND }

    public enum Feature {
        CHESS_CORE,
        CHESS_NATIVE_MOVE,
        CHESS_ANIMATION,
        CONNECT_FOUR,
        TIC_TAC_TOE,
        TIMER,
        TRIGGERS
    }

    private enum Kind { CLASS, VIRTUAL, STATIC, CTOR, GETTER, SETTER, STATIC_GETTER }

    public static final class Member {
        private final Feature feature;
        private final Kind kind;
        private final String owner;
        private final String name;
        private final String retTypeName;
        private final String[] paramTypeNames;
        private final Class<?> erasedRet;

        private Member(Feature feature, Kind kind, String owner, String name,
                       String retTypeName, Class<?> erasedRet, String... paramTypeNames) {
            this.feature = feature;
            this.kind = kind;
            this.owner = owner;
            this.name = name;
            this.retTypeName = retTypeName;
            this.erasedRet = erasedRet;
            this.paramTypeNames = paramTypeNames == null ? new String[0] : paramTypeNames.clone();
        }

        public Feature feature() { return feature; }

        private MethodType erasedType() {
            int params = switch (kind) {
                case VIRTUAL -> paramTypeNames.length + 1;
                case STATIC, CTOR -> paramTypeNames.length;
                case GETTER -> 1;
                case SETTER -> 2;
                case STATIC_GETTER, CLASS -> 0;
            };
            return MethodType.methodType(erasedRet, Collections.nCopies(params, Object.class));
        }

        @Override
        public String toString() {
            return feature + ":" + owner + "#" + name + Arrays.toString(paramTypeNames) + "->" + retTypeName;
        }
    }

    private static Member cls(Feature f, String o) {
        return new Member(f, Kind.CLASS, o, "<class>", "void", void.class);
    }

    private static Member virt(Feature f, String o, String n, String r, Class<?> er, String... p) {
        return new Member(f, Kind.VIRTUAL, o, n, r, er, p);
    }

    private static Member stat(Feature f, String o, String n, String r, Class<?> er, String... p) {
        return new Member(f, Kind.STATIC, o, n, r, er, p);
    }

    private static Member ctor(Feature f, String o, String... p) {
        return new Member(f, Kind.CTOR, o, "<init>", o, Object.class, p);
    }

    private static Member get(Feature f, String o, String field, String r, Class<?> er) {
        return new Member(f, Kind.GETTER, o, field, r, er);
    }

    private static Member set(Feature f, String o, String field, String fieldType) {
        return new Member(f, Kind.SETTER, o, field, fieldType, void.class);
    }

    private static Member sget(Feature f, String o, String field, String r, Class<?> er) {
        return new Member(f, Kind.STATIC_GETTER, o, field, r, er);
    }

    // --- Core Block / BlockEntity Classes ---
    public static final Member CHESS_BE_CLASS = cls(Feature.CHESS_CORE, C_CHESS_BE);
    public static final Member CHESS_BLOCK_CLASS = cls(Feature.CHESS_CORE, C_CHESS_BLOCK);
    public static final Member FIGURE_BLOCK_CLASS = cls(Feature.CHESS_CORE, C_FIGURE_BLOCK);
    public static final Member C4_BE_CLASS = cls(Feature.CONNECT_FOUR, C_C4_BE);
    public static final Member C4_BLOCK_CLASS = cls(Feature.CONNECT_FOUR, C_C4_BLOCK);
    public static final Member TTT_BE_CLASS = cls(Feature.TIC_TAC_TOE, C_TTT_BE);
    public static final Member TTT_BLOCK_CLASS = cls(Feature.TIC_TAC_TOE, C_TTT_BLOCK);
    public static final Member TIMER_BE_CLASS = cls(Feature.TIMER, C_TIMER_BE);
    public static final Member TIMER_BLOCK_CLASS = cls(Feature.TIMER, C_TIMER_BLOCK);
    public static final Member PRESSED_BUTTON_CLASS = cls(Feature.TIMER, C_PRESSED_BTN);

    // --- Chess Core (read/write/rebuild/selection) ---
    public static final Member CHESS_GET_BOARD = virt(Feature.CHESS_CORE, C_CHESS_BE, "getBoard", C_BOARD, Object.class);
    public static final Member CHESS_SET_BOARD = virt(Feature.CHESS_CORE, C_CHESS_BE, "setBoard", "void", void.class, C_BOARD);
    public static final Member CHESS_GET_MOVE_LOG = virt(Feature.CHESS_CORE, C_CHESS_BE, "getMoveLog", C_MOVE_LOG, Object.class);
    public static final Member CHESS_SET_HUMAN_PIECE = virt(Feature.CHESS_CORE, C_CHESS_BE, "setHumanMovedPiece", "void", void.class, C_PIECE);
    public static final Member CHESS_SET_SOURCE_TILE = virt(Feature.CHESS_CORE, C_CHESS_BE, "setSourceTile", "void", void.class, C_TILE);
    public static final Member CHESS_SET_DEST_TILE = virt(Feature.CHESS_CORE, C_CHESS_BE, "setDestinationTile", "void", void.class, C_TILE);
    public static final Member CHESS_SET_WAIT_PROMO = virt(Feature.CHESS_CORE, C_CHESS_BE, "setWaitingForPromotion", "void", void.class, "boolean");
    public static final Member CHESS_GET_WAIT_PROMO = virt(Feature.CHESS_CORE, C_CHESS_BE, "getWaitingForPromotion", "boolean", boolean.class);
    public static final Member CHESS_SET_PROMO_COORD = virt(Feature.CHESS_CORE, C_CHESS_BE, "setPromotionCoordinate", "void", void.class, "byte");
    public static final Member CHESS_GET_PROMO_COORD = virt(Feature.CHESS_CORE, C_CHESS_BE, "getPromotionCoordinate", "byte", byte.class);
    public static final Member CHESS_SET_PROMO_UUID = virt(Feature.CHESS_CORE, C_CHESS_BE, "setPromotionPlayerUUID", "void", void.class, C_UUID);
    public static final Member CHESS_GET_PLAY_ANIM = virt(Feature.CHESS_CORE, C_CHESS_BE, "getPlayPieceAnimations", "boolean", boolean.class);
    public static final Member CHESS_GET_PARTICLES = virt(Feature.CHESS_CORE, C_CHESS_BE, "getDisplayParticles", "boolean", boolean.class);
    public static final Member CHESS_ANIM_TIMER_GET = get(Feature.CHESS_CORE, C_CHESS_BE, "doingAnimationTimer", "long", long.class);
    public static final Member CHESS_ANIM_TIMER_SET = set(Feature.CHESS_CORE, C_CHESS_BE, "doingAnimationTimer", "long");
    public static final Member CHESS_MOVE_SET = set(Feature.CHESS_CORE, C_CHESS_BE, "move", C_MOVE);
    public static final Member CHESS_TRANSITION_SET = set(Feature.CHESS_CORE, C_CHESS_BE, "transition", C_TRANSITION);
    public static final Member CHESS_PLAYED_PARTICLES_SET = set(Feature.CHESS_CORE, C_CHESS_BE, "playedParticles", "boolean");

    public static final Member MOVE_LOG_CLEAR = virt(Feature.CHESS_CORE, C_MOVE_LOG, "clear", "void", void.class);
    public static final Member MOVE_LOG_ADD = virt(Feature.CHESS_CORE, C_MOVE_LOG, "addMove", "void", void.class, C_MOVE);
    public static final Member MOVE_LOG_GET_MOVES = virt(Feature.CHESS_CORE, C_MOVE_LOG, "getMoves", C_LIST, List.class);
    public static final Member FEN_CREATE_GAME = stat(Feature.CHESS_CORE, C_FEN_UTIL, "createGameFromFEN", C_BOARD, Object.class, C_STRING);
    public static final Member FEN_CREATE_GAME_4 = stat(Feature.CHESS_CORE, C_FEN_UTIL, "createGameFromFEN", C_BOARD, Object.class, C_STRING, C_STRING, "boolean", "boolean");
    public static final Member FEN_CREATE_FEN = stat(Feature.CHESS_CORE, C_FEN_UTIL, "createFENFromGame", C_STRING, String.class, C_BOARD);
    public static final Member FEN_IS_VALID = stat(Feature.CHESS_CORE, C_FEN_UTIL, "isFENValid", "boolean", boolean.class, C_STRING);

    // --- Chess Native Moves & Promotions ---
    public static final Member BOARD_GET_TILE = virt(Feature.CHESS_NATIVE_MOVE, C_BOARD, "getTile", C_TILE, Object.class, "int");
    public static final Member BOARD_CURRENT_PLAYER = virt(Feature.CHESS_NATIVE_MOVE, C_BOARD, "getCurrentChessPlayer", C_PLAYER, Object.class);
    public static final Member TILE_IS_OCCUPIED = virt(Feature.CHESS_NATIVE_MOVE, C_TILE, "isTileOccupied", "boolean", boolean.class);
    public static final Member TILE_GET_PIECE = virt(Feature.CHESS_NATIVE_MOVE, C_TILE, "getPiece", C_PIECE, Object.class);
    public static final Member PIECE_GET_COLOR = virt(Feature.CHESS_NATIVE_MOVE, C_PIECE, "getPieceColor", C_PIECE_COLOR, Object.class);
    public static final Member PIECE_GET_POS = virt(Feature.CHESS_NATIVE_MOVE, C_PIECE, "getPiecePosition", "int", int.class);
    public static final Member PIECE_GET_TYPE = virt(Feature.CHESS_NATIVE_MOVE, C_PIECE, "getPieceType", C_PIECE_TYPE, Object.class);
    public static final Member PIECE_IS_FIRST_MOVE = virt(Feature.CHESS_NATIVE_MOVE, C_PIECE, "isFirstMove", "boolean", boolean.class);
    public static final Member MOVE_FACTORY_CREATE = stat(Feature.CHESS_NATIVE_MOVE, C_MOVE_FACTORY, "createMove", C_MOVE, Object.class, C_BOARD, "int", "int");
    public static final Member PLAYER_MAKE_MOVE = virt(Feature.CHESS_NATIVE_MOVE, C_PLAYER, "makeMove", C_TRANSITION, Object.class, C_MOVE);
    public static final Member PLAYER_GET_COLOR = virt(Feature.CHESS_NATIVE_MOVE, C_PLAYER, "getPieceColor", C_PIECE_COLOR, Object.class);
    public static final Member TRANSITION_STATUS = virt(Feature.CHESS_NATIVE_MOVE, C_TRANSITION, "getMoveStatus", C_MOVE_STATUS, Object.class);
    public static final Member TRANSITION_BOARD = virt(Feature.CHESS_NATIVE_MOVE, C_TRANSITION, "getTransitionBoard", C_BOARD, Object.class);
    public static final Member MOVE_STATUS_IS_DONE = virt(Feature.CHESS_NATIVE_MOVE, C_MOVE_STATUS, "isDone", "boolean", boolean.class);
    public static final Member MOVE_IS_PROMO = virt(Feature.CHESS_NATIVE_MOVE, C_MOVE, "isPawnPromotion", "boolean", boolean.class);
    public static final Member MOVE_IS_ATTACK = virt(Feature.CHESS_NATIVE_MOVE, C_MOVE, "isAttack", "boolean", boolean.class);
    public static final Member MOVE_IS_EP = virt(Feature.CHESS_NATIVE_MOVE, C_MOVE, "isEnPassantMove", "boolean", boolean.class);
    public static final Member MOVE_GET_PIECE = virt(Feature.CHESS_NATIVE_MOVE, C_MOVE, "getMovedPiece", C_PIECE, Object.class);
    public static final Member MOVE_GET_CURRENT = virt(Feature.CHESS_NATIVE_MOVE, C_MOVE, "getCurrentCoordinate", "int", int.class);
    public static final Member MOVE_GET_DEST = virt(Feature.CHESS_NATIVE_MOVE, C_MOVE, "getDestinationCoordinate", "int", int.class);
    public static final Member BUILDER_CTOR = ctor(Feature.CHESS_NATIVE_MOVE, C_BOARD_BUILDER);
    public static final Member BUILDER_SET_PIECE = virt(Feature.CHESS_NATIVE_MOVE, C_BOARD_BUILDER, "setPiece", C_BOARD_BUILDER, Object.class, C_PIECE);
    public static final Member BUILDER_SET_MAKER = virt(Feature.CHESS_NATIVE_MOVE, C_BOARD_BUILDER, "setMoveMaker", C_BOARD_BUILDER, Object.class, C_PIECE_COLOR);
    public static final Member BUILDER_BUILD = virt(Feature.CHESS_NATIVE_MOVE, C_BOARD_BUILDER, "build", C_BOARD, Object.class);
    public static final Member QUEEN_CTOR = ctor(Feature.CHESS_NATIVE_MOVE, C_QUEEN, C_PIECE_COLOR, "int");
    public static final Member ROOK_CTOR = ctor(Feature.CHESS_NATIVE_MOVE, C_ROOK, C_PIECE_COLOR, "int");
    public static final Member BISHOP_CTOR = ctor(Feature.CHESS_NATIVE_MOVE, C_BISHOP, C_PIECE_COLOR, "int");
    public static final Member KNIGHT_CTOR = ctor(Feature.CHESS_NATIVE_MOVE, C_KNIGHT, C_PIECE_COLOR, "int");
    public static final Member PAWN_PROMO_CTOR = ctor(Feature.CHESS_NATIVE_MOVE, C_PAWN_PROMO, C_MOVE, C_STRING);

    // --- Chess Animations & Particles ---
    public static final Member NET_CHESS_ANIM_1 = stat(Feature.CHESS_ANIMATION, C_NET_UTIL, "setChessAnimationForAllTracking", "void", void.class, C_LEVEL, C_BLOCK_POS, "byte");
    public static final Member NET_CHESS_ANIM_MOVE = stat(Feature.CHESS_ANIMATION, C_NET_UTIL, "setChessAnimationForAllTracking", "void", void.class, C_LEVEL, C_BLOCK_POS, "byte", "byte", "byte");
    public static final Member NET_CHESS_PARTICLES = stat(Feature.CHESS_ANIMATION, C_NET_UTIL, "playChesParticlesFromServer", "void", void.class, C_LEVEL, C_BLOCK_POS, "byte", "boolean", "float", "float", "float");

    // --- Connect Four ---
    public static final Member C4_GET_COLUMNS = virt(Feature.CONNECT_FOUR, C_C4_BE, "getColumns", C_STRING_ARRAY, String[].class);
    public static final Member C4_ADD_PIECE = virt(Feature.CONNECT_FOUR, C_C4_BE, "addPieceToColumn", "void", void.class, "byte");
    public static final Member C4_RESET = virt(Feature.CONNECT_FOUR, C_C4_BE, "reset", "void", void.class);
    public static final Member C4_TOTAL_PIECES = virt(Feature.CONNECT_FOUR, C_C4_BE, "getTotalPieces", "int", int.class);
    public static final Member NET_C4_ANIM = stat(Feature.CONNECT_FOUR, C_NET_UTIL, "setConnectFourAnimationForAllTracking", "void", void.class, C_LEVEL, C_BLOCK_POS, "byte");

    // --- Tic-Tac-Toe ---
    public static final Member TTT_GET_GAME = virt(Feature.TIC_TAC_TOE, C_TTT_BE, "getTicTacToeGame", C_STRING, String.class);
    public static final Member TTT_SET_GAME = virt(Feature.TIC_TAC_TOE, C_TTT_BE, "setTicTacToeGame", "void", void.class, C_STRING);
    public static final Member TTT_SET_FRAME_AT = virt(Feature.TIC_TAC_TOE, C_TTT_BE, "setTicTacToeFrameAt", "void", void.class, "int", "int");
    public static final Member TTT_RESET_FRAMES = virt(Feature.TIC_TAC_TOE, C_TTT_BE, "resetFrames", "void", void.class);

    // --- Chess Timer (Independent Feature) ---
    public static final Member TIMER_GET_LEFT = virt(Feature.TIMER, C_TIMER_BE, "getLeftTimer", "long", long.class);
    public static final Member TIMER_GET_RIGHT = virt(Feature.TIMER, C_TIMER_BE, "getRightTimer", "long", long.class);
    public static final Member TIMER_MOD_LEFT = virt(Feature.TIMER, C_TIMER_BE, "modifyLeftTimer", "void", void.class, "long");
    public static final Member TIMER_MOD_RIGHT = virt(Feature.TIMER, C_TIMER_BE, "modifyRightTimer", "void", void.class, "long");
    public static final Member TIMER_RESET = virt(Feature.TIMER, C_TIMER_BE, "resetTimers", "void", void.class);
    public static final Member TIMER_LEFT_CACHE_SET = set(Feature.TIMER, C_TIMER_BE, "leftTimerCache", "long");
    public static final Member TIMER_RIGHT_CACHE_SET = set(Feature.TIMER, C_TIMER_BE, "rightTimerCache", "long");
    public static final Member TIMER_LAST_SWITCH_SET = set(Feature.TIMER, C_TIMER_BE, "lastSwitchTime", "long");
    public static final Member TIMER_PRESSED_PROP = sget(Feature.TIMER, C_TIMER_BLOCK, "PRESSED_BUTTON", C_ENUM_PROP, Object.class);
    public static final Member NET_TIMER_SOUND = stat(Feature.TIMER, C_NET_UTIL, "playChesTimerSoundFromServer", "void", void.class, C_LEVEL, C_BLOCK_POS, "byte");

    // --- Advancement Triggers (Optional) ---
    public static final Member TRIG_CHESS_MOVE = sget(Feature.TRIGGERS, C_TRIGGERS, "MAKE_CHESS_MOVE", C_BASE_TRIGGER, Object.class);
    public static final Member TRIG_CHECKMATE = sget(Feature.TRIGGERS, C_TRIGGERS, "MAKE_CHECK_MATE_MOVE", C_BASE_TRIGGER, Object.class);
    public static final Member TRIG_EN_PASSANT = sget(Feature.TRIGGERS, C_TRIGGERS, "MAKE_EN_PASSANT_MOVE", C_BASE_TRIGGER, Object.class);
    public static final Member TRIG_C4_WIN = sget(Feature.TRIGGERS, C_TRIGGERS, "MAKE_CONNECT_FOUR_VICTORY_MOVE", C_BASE_TRIGGER, Object.class);
    public static final Member BASE_TRIGGER_FIRE = virt(Feature.TRIGGERS, C_BASE_TRIGGER, "trigger", "void", void.class, C_SERVER_PLAYER);

    public static final List<Member> MANIFEST = List.of(
            CHESS_BE_CLASS, CHESS_BLOCK_CLASS, FIGURE_BLOCK_CLASS,
            C4_BE_CLASS, C4_BLOCK_CLASS, TTT_BE_CLASS, TTT_BLOCK_CLASS,
            TIMER_BE_CLASS, TIMER_BLOCK_CLASS, PRESSED_BUTTON_CLASS,
            CHESS_GET_BOARD, CHESS_SET_BOARD, CHESS_GET_MOVE_LOG,
            CHESS_SET_HUMAN_PIECE, CHESS_SET_SOURCE_TILE, CHESS_SET_DEST_TILE,
            CHESS_SET_WAIT_PROMO, CHESS_GET_WAIT_PROMO, CHESS_SET_PROMO_COORD, CHESS_GET_PROMO_COORD,
            CHESS_SET_PROMO_UUID, CHESS_GET_PLAY_ANIM, CHESS_GET_PARTICLES,
            CHESS_ANIM_TIMER_GET, CHESS_ANIM_TIMER_SET, CHESS_MOVE_SET, CHESS_TRANSITION_SET, CHESS_PLAYED_PARTICLES_SET,
            MOVE_LOG_CLEAR, MOVE_LOG_ADD, MOVE_LOG_GET_MOVES,
            FEN_CREATE_GAME, FEN_CREATE_GAME_4, FEN_CREATE_FEN, FEN_IS_VALID,
            BOARD_GET_TILE, BOARD_CURRENT_PLAYER, TILE_IS_OCCUPIED, TILE_GET_PIECE,
            PIECE_GET_COLOR, PIECE_GET_POS, PIECE_GET_TYPE, PIECE_IS_FIRST_MOVE,
            MOVE_FACTORY_CREATE, PLAYER_MAKE_MOVE, PLAYER_GET_COLOR,
            TRANSITION_STATUS, TRANSITION_BOARD, MOVE_STATUS_IS_DONE,
            MOVE_IS_PROMO, MOVE_IS_ATTACK, MOVE_IS_EP, MOVE_GET_PIECE, MOVE_GET_CURRENT, MOVE_GET_DEST,
            BUILDER_CTOR, BUILDER_SET_PIECE, BUILDER_SET_MAKER, BUILDER_BUILD,
            QUEEN_CTOR, ROOK_CTOR, BISHOP_CTOR, KNIGHT_CTOR, PAWN_PROMO_CTOR,
            NET_CHESS_ANIM_1, NET_CHESS_ANIM_MOVE, NET_CHESS_PARTICLES,
            C4_GET_COLUMNS, C4_ADD_PIECE, C4_RESET, C4_TOTAL_PIECES, NET_C4_ANIM,
            TTT_GET_GAME, TTT_SET_GAME, TTT_SET_FRAME_AT, TTT_RESET_FRAMES,
            TIMER_GET_LEFT, TIMER_GET_RIGHT, TIMER_MOD_LEFT, TIMER_MOD_RIGHT, TIMER_RESET,
            TIMER_LEFT_CACHE_SET, TIMER_RIGHT_CACHE_SET, TIMER_LAST_SWITCH_SET, TIMER_PRESSED_PROP, NET_TIMER_SOUND,
            TRIG_CHESS_MOVE, TRIG_CHECKMATE, TRIG_EN_PASSANT, TRIG_C4_WIN, BASE_TRIGGER_FIRE
    );

    public static final class Resolution {
        private final Status status;
        private final Map<Member, Object> resolved;
        private final List<String> unresolved;
        private final Map<Feature, List<String>> unresolvedByFeature;

        private Resolution(Status status, Map<Member, Object> resolved,
                           List<String> unresolved, Map<Feature, List<String>> unresolvedByFeature) {
            this.status = status;
            this.resolved = resolved;
            this.unresolved = List.copyOf(unresolved);
            this.unresolvedByFeature = unresolvedByFeature;
        }

        public Status status() { return status; }
        public List<String> unresolved() { return unresolved; }
        public boolean isFeatureBound(Feature f) {
            if (status == Status.ABSENT) return false;
            List<String> missing = unresolvedByFeature.get(f);
            return missing == null || missing.isEmpty();
        }
        public List<String> unresolvedFor(Feature f) {
            return Collections.unmodifiableList(unresolvedByFeature.getOrDefault(f, List.of()));
        }
        public boolean isPresent(Member m) { return resolved.containsKey(m); }
        public Class<?> cls(Member m) { return resolved.get(m) instanceof Class<?> c ? c : null; }
        public MethodHandle handle(Member m) {
            return resolved.get(m) instanceof MethodHandle h ? h : MethodHandles.empty(m.erasedType());
        }

        public TabletopBoardBridge.CapabilityState chessBindingState() {
            if (status == Status.ABSENT) return TabletopBoardBridge.CapabilityState.ABSENT;
            if (isFeatureBound(Feature.CHESS_CORE) && isFeatureBound(Feature.CHESS_NATIVE_MOVE)) {
                return isFeatureBound(Feature.CHESS_ANIMATION)
                        ? TabletopBoardBridge.CapabilityState.OPERATIONAL
                        : TabletopBoardBridge.CapabilityState.PARTIAL;
            }
            return isFeatureBound(Feature.CHESS_CORE)
                    ? TabletopBoardBridge.CapabilityState.PARTIAL
                    : TabletopBoardBridge.CapabilityState.INCOMPATIBLE;
        }

        public TabletopBoardBridge.CapabilityState connectFourBindingState() {
            if (status == Status.ABSENT) return TabletopBoardBridge.CapabilityState.ABSENT;
            return isFeatureBound(Feature.CONNECT_FOUR)
                    ? TabletopBoardBridge.CapabilityState.OPERATIONAL
                    : TabletopBoardBridge.CapabilityState.INCOMPATIBLE;
        }

        public TabletopBoardBridge.CapabilityState ticTacToeBindingState() {
            if (status == Status.ABSENT) return TabletopBoardBridge.CapabilityState.ABSENT;
            return isFeatureBound(Feature.TIC_TAC_TOE)
                    ? TabletopBoardBridge.CapabilityState.OPERATIONAL
                    : TabletopBoardBridge.CapabilityState.INCOMPATIBLE;
        }

        public TabletopBoardBridge.CapabilityState timerBindingState() {
            if (status == Status.ABSENT) return TabletopBoardBridge.CapabilityState.ABSENT;
            return isFeatureBound(Feature.TIMER)
                    ? TabletopBoardBridge.CapabilityState.OPERATIONAL
                    : TabletopBoardBridge.CapabilityState.INCOMPATIBLE;
        }
    }

    private static volatile Resolution liveResolution;

    private TableTopCraftBinding() {}

    /** Resolves once on first access after mod discovery. */
    public static Resolution live() {
        Resolution cur = liveResolution;
        if (cur == null) {
            synchronized (TableTopCraftBinding.class) {
                cur = liveResolution;
                if (cur == null) {
                    cur = resolveAgainst(TableTopCraftBinding.class.getClassLoader());
                    liveResolution = cur;
                }
            }
        }
        return cur;
    }

    public static Resolution resolveAgainst(ClassLoader loader) {
        boolean anyCoreClass = loadOrNull(loader, C_CHESS_BE) != null
                || loadOrNull(loader, C_C4_BE) != null
                || loadOrNull(loader, C_TTT_BE) != null;
        if (!anyCoreClass) {
            return new Resolution(Status.ABSENT, Map.of(), List.of(), Map.of());
        }

        Map<Member, Object> resolved = new IdentityHashMap<>();
        List<String> missing = new ArrayList<>();
        Map<Feature, List<String>> missingByFeature = new EnumMap<>(Feature.class);
        for (Feature f : Feature.values()) {
            missingByFeature.put(f, new ArrayList<>());
        }

        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (Member m : MANIFEST) {
            try {
                Class<?> owner = loadOrNull(loader, m.owner);
                if (owner == null) {
                    missing.add(m.toString());
                    missingByFeature.get(m.feature).add(m.toString());
                    continue;
                }
                Object val = switch (m.kind) {
                    case CLASS -> owner;
                    case VIRTUAL, STATIC -> bindExactMethod(lookup, owner, m);
                    case CTOR -> bindExactConstructor(lookup, owner, m);
                    case GETTER -> bindExactField(lookup, owner, m, true, false);
                    case SETTER -> bindExactField(lookup, owner, m, false, false);
                    case STATIC_GETTER -> bindExactField(lookup, owner, m, true, true);
                };
                if (val == null) {
                    missing.add(m.toString());
                    missingByFeature.get(m.feature).add(m.toString());
                } else {
                    resolved.put(m, val);
                }
            } catch (Throwable t) {
                missing.add(m.toString() + " (" + t.getClass().getSimpleName() + ")");
                missingByFeature.get(m.feature).add(m.toString());
            }
        }
        return new Resolution(missing.isEmpty() ? Status.BOUND : Status.PARTIAL, resolved, missing, missingByFeature);
    }

    private static Class<?> loadOrNull(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            return null;
        }
    }

    private static MethodHandle bindExactMethod(MethodHandles.Lookup lookup, Class<?> owner, Member m)
            throws IllegalAccessException {
        boolean expectStatic = m.kind == Kind.STATIC;
        for (Method cand : owner.getMethods()) {
            if (cand.isBridge() || cand.isSynthetic()) continue;
            if (!cand.getName().equals(m.name)) continue;
            if (Modifier.isStatic(cand.getModifiers()) != expectStatic) continue;
            if (!typeNameMatches(cand.getReturnType(), m.retTypeName)) continue;
            if (!paramsMatch(cand.getParameterTypes(), m.paramTypeNames)) continue;
            cand.setAccessible(true);
            return lookup.unreflect(cand).asFixedArity().asType(m.erasedType());
        }
        return null;
    }

    private static MethodHandle bindExactConstructor(MethodHandles.Lookup lookup, Class<?> owner, Member m)
            throws IllegalAccessException {
        for (Constructor<?> cand : owner.getDeclaredConstructors()) {
            if (cand.isSynthetic()) continue;
            if (!paramsMatch(cand.getParameterTypes(), m.paramTypeNames)) continue;
            cand.setAccessible(true);
            return lookup.unreflectConstructor(cand).asFixedArity().asType(m.erasedType());
        }
        return null;
    }

    private static MethodHandle bindExactField(MethodHandles.Lookup lookup, Class<?> owner, Member m,
                                               boolean getter, boolean expectStatic)
            throws IllegalAccessException {
        for (Class<?> c = owner; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(m.name);
                if (Modifier.isStatic(f.getModifiers()) != expectStatic) continue;
                if (!typeNameMatches(f.getType(), m.retTypeName)) continue;
                f.setAccessible(true);
                MethodHandle h = getter ? lookup.unreflectGetter(f) : lookup.unreflectSetter(f);
                return h.asFixedArity().asType(m.erasedType());
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }

    private static boolean paramsMatch(Class<?>[] actual, String[] expected) {
        if (actual.length != expected.length) return false;
        for (int i = 0; i < actual.length; i++) {
            if (!typeNameMatches(actual[i], expected[i])) return false;
        }
        return true;
    }

    private static boolean typeNameMatches(Class<?> cls, String expectedName) {
        return cls != null && cls.getName().equals(expectedName);
    }
}
