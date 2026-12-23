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
 * Blocks native "Load FEN" overwrites (including from previously opened settings screens)
 * while a board is reserved by an active or paused Activities match.
 */
@Pseudo
@Mixin(targets = "andrews.table_top_craft.network.server.MessageServerLoadFEN", remap = false)
public abstract class TtcLoadFenMixin {

    @Inject(method = "lambda$handle$0", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcaactivities$guardLoadFen(Player player, BlockPos pos, String fen, @Coerce Object msg, CallbackInfo ci) {
        if (player != null && TtcGuardRegistry.shouldBlockNativeBoardMutation(player.level(), pos, player, "ttc_chess_load_fen")) {
            ci.cancel();
        }
    }
}
