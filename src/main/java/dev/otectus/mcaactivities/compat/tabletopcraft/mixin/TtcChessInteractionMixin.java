package dev.otectus.mcaactivities.compat.tabletopcraft.mixin;

import dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Guards Table Top Craft's server-thread chess interaction handler on reserved boards.
 */
@Pseudo
@Mixin(targets = "andrews.table_top_craft.network.server.MessageServerDoChessBoardInteraction", remap = false)
public abstract class TtcChessInteractionMixin {

    @Inject(method = "lambda$handle$0", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcaactivities$guardChessInteraction(ServerPlayer player, BlockPos pos, byte tileCoord, CallbackInfo ci) {
        if (player != null && TtcGuardRegistry.shouldBlockNativeBoardMutation(player.level(), pos, player, "ttc_chess_interact")) {
            ci.cancel();
        }
    }
}
