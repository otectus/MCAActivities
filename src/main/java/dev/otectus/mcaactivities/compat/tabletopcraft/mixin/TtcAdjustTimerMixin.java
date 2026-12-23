package dev.otectus.mcaactivities.compat.tabletopcraft.mixin;

import dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blocks unauthorized time adjustments on a chess clock paired to an active Activities match.
 */
@Pseudo
@Mixin(targets = "andrews.table_top_craft.network.server.MessageServerAdjustChessTimerTime", remap = false)
public abstract class TtcAdjustTimerMixin {

    @Inject(method = "lambda$handle$2", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcaactivities$guardAdjustTimer(Player player, @Coerce Object modType, @Coerce Object category,
                                                       BlockPos pos, CallbackInfo ci) {
        if (player != null && TtcGuardRegistry.shouldBlockNativeBoardMutation(player.level(), pos, player, "ttc_timer_adjust")) {
            ci.cancel();
        }
    }
}
