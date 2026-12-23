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
 * Blocks native "New Chess Game" resets (including from previously opened settings screens)
 * while a board is reserved by an active or paused Activities match.
 */
@Pseudo
@Mixin(targets = "andrews.table_top_craft.network.server.MessageServerNewChessGame", remap = false)
public abstract class TtcNewChessGameMixin {

    @Inject(method = "lambda$handle$0", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcaactivities$guardNewChessGame(Player player, BlockPos pos, @Coerce Object msg, CallbackInfo ci) {
        if (player != null && TtcGuardRegistry.shouldBlockNativeBoardMutation(player.level(), pos, player, "ttc_chess_new_game")) {
            ci.cancel();
        }
    }
}
