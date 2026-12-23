package dev.otectus.mcaactivities.compat.tabletopcraft.mixin;

import dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Blocks unauthorized pause actions on a chess clock paired to an active Activities match.
 */
@Pseudo
@Mixin(targets = "andrews.table_top_craft.network.server.MessageServerPauseChessTimer", remap = false)
public abstract class TtcPauseTimerMixin {

    @Inject(method = "lambda$handle$0", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcaactivities$guardPauseTimer(Player player, BlockPos pos, CallbackInfo ci) {
        if (player != null && TtcGuardRegistry.shouldBlockNativeBoardMutation(player.level(), pos, player, "ttc_timer_pause")) {
            ci.cancel();
        }
    }
}
