package dev.otectus.mcaactivities.compat.tabletopcraft;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Zero-static-linkage reflective binding for Table Top Craft (Forge 1.20.1).
 * Uses MethodHandles with dotted class names so standalone/NeoForge builds run cleanly without TTC.
 */
public final class TableTopCraftBinding {
    private static final String C_CHESS_BE = "andrews.table_top_craft.block_entities.ChessBlockEntity";
    private static final String C_C4_BE = "andrews.table_top_craft.block_entities.ConnectFourBlockEntity";
    private static final String C_TTT_BE = "andrews.table_top_craft.block_entities.TicTacToeBlockEntity";
    private static final String C_TIMER_BE = "andrews.table_top_craft.block_entities.ChessTimerBlockEntity";
    private static final String C_FEN_UTIL = "andrews.table_top_craft.game_logic.chess.pgn.FenUtil";
    private static final String C_MOVE_LOG = "andrews.table_top_craft.game_logic.chess.board.ChessMoveLog";
    private static final String C_NET_UTIL = "andrews.table_top_craft.util.NetworkUtil";

    public enum Status { ABSENT, PARTIAL, BOUND }
    private enum Kind { CLASS, VIRTUAL, STATIC, GETTER, SETTER }

    public static final class Member {
        private final Kind kind;
        private final String owner;
        private final String name;
        private final Class<?> ret;
        private final int arity;
        private final boolean required;

        private Member(Kind kind, String owner, String name, Class<?> ret, int arity, boolean required) {
            this.kind = kind;
            this.owner = owner;
            this.name = name;
            this.ret = ret;
            this.arity = arity;
            this.required = required;
        }

        private MethodType erasedType() {
            int params = switch (kind) {
                case VIRTUAL, GETTER -> arity + 1;
                case STATIC -> arity;
                case SETTER -> 2;
                case CLASS -> 0;
            };
            return MethodType.methodType(ret, Collections.nCopies(params, Object.class));
        }

        @Override
        public String toString() { return owner + "#" + name + "/" + arity; }
    }

    private static Member cls(String o) { return new Member(Kind.CLASS, o, "<class>", void.class, 0, true); }
    private static Member virt(String o, String n, Class<?> r, int a) { return new Member(Kind.VIRTUAL, o, n, r, a, true); }
    private static Member stat(String o, String n, Class<?> r, int a) { return new Member(Kind.STATIC, o, n, r, a, true); }
    private static Member get(String o, String f, Class<?> r) { return new Member(Kind.GETTER, o, f, r, 0, true); }
    private static Member set(String o, String f) { return new Member(Kind.SETTER, o, f, void.class, 1, true); }

    public static final Member CHESS_BE_CLASS = cls(C_CHESS_BE);
    public static final Member C4_BE_CLASS = cls(C_C4_BE);
    public static final Member TTT_BE_CLASS = cls(C_TTT_BE);
    public static final Member TIMER_BE_CLASS = cls(C_TIMER_BE);

    public static final Member CHESS_GET_BOARD = virt(C_CHESS_BE, "getBoard", Object.class, 0);
    public static final Member CHESS_SET_BOARD = virt(C_CHESS_BE, "setBoard", void.class, 1);
    public static final Member CHESS_GET_MOVE_LOG = virt(C_CHESS_BE, "getMoveLog", Object.class, 0);
    public static final Member CHESS_SET_HUMAN_PIECE = virt(C_CHESS_BE, "setHumanMovedPiece", void.class, 1);
    public static final Member CHESS_SET_SOURCE_TILE = virt(C_CHESS_BE, "setSourceTile", void.class, 1);
    public static final Member CHESS_SET_WAIT_PROMO = virt(C_CHESS_BE, "setWaitingForPromotion", void.class, 1);
    public static final Member CHESS_GET_WAIT_PROMO = virt(C_CHESS_BE, "getWaitingForPromotion", boolean.class, 0);
    public static final Member CHESS_SET_PROMO_COORD = virt(C_CHESS_BE, "setPromotionCoordinate", void.class, 1);
    public static final Member CHESS_ANIM_TIMER_GET = get(C_CHESS_BE, "doingAnimationTimer", long.class);
    public static final Member CHESS_ANIM_TIMER_SET = set(C_CHESS_BE, "doingAnimationTimer");
    public static final Member CHESS_MOVE_SET = set(C_CHESS_BE, "move");
    public static final Member CHESS_TRANSITION_SET = set(C_CHESS_BE, "transition");

    public static final Member MOVE_LOG_CLEAR = virt(C_MOVE_LOG, "clear", void.class, 0);
    public static final Member FEN_CREATE_GAME = stat(C_FEN_UTIL, "createGameFromFEN", Object.class, 1);
    public static final Member FEN_CREATE_FEN = stat(C_FEN_UTIL, "createFENFromGame", String.class, 1);
    public static final Member FEN_IS_VALID = stat(C_FEN_UTIL, "isFENValid", boolean.class, 1);

    public static final Member C4_GET_COLUMNS = virt(C_C4_BE, "getColumns", String[].class, 0);
    public static final Member C4_ADD_PIECE = virt(C_C4_BE, "addPieceToColumn", void.class, 1);
    public static final Member C4_RESET = virt(C_C4_BE, "reset", void.class, 0);
    public static final Member C4_TOTAL_PIECES = virt(C_C4_BE, "getTotalPieces", int.class, 0);

    public static final Member TTT_GET_GAME = virt(C_TTT_BE, "getTicTacToeGame", String.class, 0);
    public static final Member TTT_SET_GAME = virt(C_TTT_BE, "setTicTacToeGame", void.class, 1);
    public static final Member TTT_RESET_FRAMES = virt(C_TTT_BE, "resetFrames", void.class, 0);

    public static final Member NET_CHESS_ANIM_1 = stat(C_NET_UTIL, "setChessAnimationForAllTracking", void.class, 3);
    public static final Member NET_CHESS_ANIM_MOVE = stat(C_NET_UTIL, "setChessAnimationForAllTracking", void.class, 5);
    public static final Member NET_C4_ANIM = stat(C_NET_UTIL, "setConnectFourAnimationForAllTracking", void.class, 3);

    public static final List<Member> MANIFEST = List.of(
            CHESS_BE_CLASS, C4_BE_CLASS, TTT_BE_CLASS, TIMER_BE_CLASS,
            CHESS_GET_BOARD, CHESS_SET_BOARD, CHESS_GET_MOVE_LOG,
            CHESS_SET_HUMAN_PIECE, CHESS_SET_SOURCE_TILE, CHESS_SET_WAIT_PROMO, CHESS_GET_WAIT_PROMO,
            CHESS_SET_PROMO_COORD, CHESS_ANIM_TIMER_GET, CHESS_ANIM_TIMER_SET, CHESS_MOVE_SET, CHESS_TRANSITION_SET,
            MOVE_LOG_CLEAR, FEN_CREATE_GAME, FEN_CREATE_FEN, FEN_IS_VALID,
            C4_GET_COLUMNS, C4_ADD_PIECE, C4_RESET, C4_TOTAL_PIECES,
            TTT_GET_GAME, TTT_SET_GAME, TTT_RESET_FRAMES,
            NET_CHESS_ANIM_1, NET_CHESS_ANIM_MOVE, NET_C4_ANIM
    );

    public static final class Resolution {
        private final Status status;
        private final Map<Member, Object> resolved;
        private final List<String> unresolved;

        private Resolution(Status status, Map<Member, Object> resolved, List<String> unresolved) {
            this.status = status;
            this.resolved = resolved;
            this.unresolved = List.copyOf(unresolved);
        }

        public Status status() { return status; }
        public List<String> unresolved() { return unresolved; }
        public Class<?> cls(Member m) { return resolved.get(m) instanceof Class<?> c ? c : null; }
        public MethodHandle handle(Member m) {
            return resolved.get(m) instanceof MethodHandle h ? h : MethodHandles.empty(m.erasedType());
        }
    }

    private static final Resolution LIVE = resolveAgainst(TableTopCraftBinding.class.getClassLoader());

    private TableTopCraftBinding() {}

    public static Resolution live() { return LIVE; }

    public static Resolution resolveAgainst(ClassLoader loader) {
        if (loadOrNull(loader, C_CHESS_BE) == null) {
            return new Resolution(Status.ABSENT, Map.of(), List.of());
        }
        Map<Member, Object> resolved = new IdentityHashMap<>();
        List<String> missing = new ArrayList<>();
        MethodHandles.Lookup lookup = MethodHandles.lookup();
        for (Member m : MANIFEST) {
            try {
                Class<?> owner = loadOrNull(loader, m.owner);
                if (owner == null) {
                    if (m.required) missing.add(m.toString());
                    continue;
                }
                Object val = switch (m.kind) {
                    case CLASS -> owner;
                    case VIRTUAL, STATIC -> bindMethod(lookup, owner, m);
                    case GETTER -> bindField(lookup, owner, m, true);
                    case SETTER -> bindField(lookup, owner, m, false);
                };
                if (val == null) {
                    if (m.required) missing.add(m.toString());
                } else {
                    resolved.put(m, val);
                }
            } catch (Throwable t) {
                if (m.required) missing.add(m.toString());
            }
        }
        return new Resolution(missing.isEmpty() ? Status.BOUND : Status.PARTIAL, resolved, missing);
    }

    private static Class<?> loadOrNull(ClassLoader loader, String name) {
        try {
            return Class.forName(name, false, loader);
        } catch (Throwable t) {
            return null;
        }
    }

    private static MethodHandle bindMethod(MethodHandles.Lookup lookup, Class<?> owner, Member m) throws IllegalAccessException {
        for (Method cand : owner.getMethods()) {
            if (cand.isBridge() || !cand.getName().equals(m.name)
                    || cand.getParameterCount() != m.arity
                    || Modifier.isStatic(cand.getModifiers()) != (m.kind == Kind.STATIC)) {
                continue;
            }
            cand.setAccessible(true);
            return lookup.unreflect(cand).asFixedArity().asType(m.erasedType());
        }
        return null;
    }

    private static MethodHandle bindField(MethodHandles.Lookup lookup, Class<?> owner, Member m, boolean getter)
            throws IllegalAccessException {
        for (Class<?> c = owner; c != null && c != Object.class; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(m.name);
                f.setAccessible(true);
                MethodHandle h = getter ? lookup.unreflectGetter(f) : lookup.unreflectSetter(f);
                return h.asFixedArity().asType(m.erasedType());
            } catch (NoSuchFieldException ignored) {
            }
        }
        return null;
    }
}
