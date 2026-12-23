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
 * Guards Table Top Craft's server-thread pawn promotion handler on reserved boards.
 */
@Pseudo
@Mixin(targets = "andrews.table_top_craft.network.server.MessageServerDoPawnPromotion", remap = false)
public abstract class TtcChessPromotionMixin {

    @Inject(method = "lambda$handle$0", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcaactivities$guardPawnPromotion(Player player, BlockPos pos, byte pieceType, CallbackInfo ci) {
        if (player != null && TtcGuardRegistry.shouldBlockNativeBoardMutation(player.level(), pos, player, "ttc_chess_promo")) {
            ci.cancel();
        }
    }
}
