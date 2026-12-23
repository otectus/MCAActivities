package dev.otectus.mcaactivities.compat.tabletopcraft;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Runtime hook registry bridging optional Table Top Craft server-thread mixins to
 * Activities board reservation authority without loading any mixin-package classes
 * or static TTC bytecode from mod code.
 */
public final class TtcGuardRegistry {
    public static final String PROP_DECISION = "mcaactivities.ttc.hooks.decision";
    public static final String PROP_VERSION = "mcaactivities.ttc.hooks.version";
    public static final String PROP_APPLIED = "mcaactivities.ttc.hooks.applied";
    public static final String PROP_FAILED = "mcaactivities.ttc.hooks.failed";

    public interface MutationGuard {
        boolean shouldBlockNativeBoardMutation(Level level, BlockPos pos, Player actor, String route);
        boolean shouldSuppressNativeClockTick(Level level, BlockPos pos);
    }

    private static volatile MutationGuard guard;

    private TtcGuardRegistry() {}

    public static void setGuard(MutationGuard nextGuard) {
        guard = nextGuard;
    }

    public static void clearGuard() {
        guard = null;
    }

    public static boolean shouldBlockNativeBoardMutation(Level level, BlockPos pos, Player actor, String route) {
        MutationGuard g = guard;
        if (g == null || level == null || pos == null || level.isClientSide()) {
            return false;
        }
        return g.shouldBlockNativeBoardMutation(level, pos, actor, route);
    }

    public static boolean shouldSuppressNativeClockTick(Level level, BlockPos pos) {
        MutationGuard g = guard;
        if (g == null || level == null || pos == null || level.isClientSide()) {
            return false;
        }
        return g.shouldSuppressNativeClockTick(level, pos);
    }

    public static String detectedModVersion() {
        return System.getProperty(PROP_VERSION, "");
    }

    public static String hookDecision() {
        return System.getProperty(PROP_DECISION, "unloaded");
    }

    public static Set<String> appliedMixins() {
        String raw = System.getProperty(PROP_APPLIED, "");
        if (raw.isBlank()) return Set.of();
        Set<String> set = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) set.add(trimmed);
        }
        return Collections.unmodifiableSet(set);
    }

    public static Set<String> failedMixins() {
        String raw = System.getProperty(PROP_FAILED, "");
        if (raw.isBlank()) return Set.of();
        Set<String> set = new LinkedHashSet<>();
        for (String part : raw.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) set.add(trimmed);
        }
        return Collections.unmodifiableSet(set);
    }

    public static boolean hasChessMutationAuthority() {
        Set<String> applied = appliedMixins();
        return applied.containsAll(Arrays.asList(
                "TtcChessInteractionMixin",
                "TtcChessPromotionMixin",
                "TtcNewChessGameMixin",
                "TtcLoadFenMixin"
        ));
    }

    public static boolean hasConnectFourMutationAuthority() {
        return appliedMixins().contains("TtcConnectFourInteractionMixin");
    }

    public static boolean hasTimerMutationAuthority() {
        Set<String> applied = appliedMixins();
        return applied.containsAll(Arrays.asList(
                "TtcAdjustTimerMixin",
                "TtcPauseTimerMixin",
                "TtcResetTimerMixin",
                "TtcChessTimerTickMixin"
        ));
    }
}
