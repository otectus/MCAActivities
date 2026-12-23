package dev.otectus.mcaactivities.compat.tabletopcraft.mixin;

import dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Suppresses native 1-second decrement on a paired chess clock ONLY while Activities owns the
 * authoritative millisecond countdown, preventing duplicate decrements and clock drift.
 * Unpaired clocks continue ticking natively with zero change.
 */
@Pseudo
@Mixin(targets = "andrews.table_top_craft.block_entities.ChessTimerBlockEntity", remap = false)
public abstract class TtcChessTimerTickMixin {

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true, remap = false)
    private static void mcaactivities$guardTimerTick(Level level, BlockPos pos, BlockState state,
                                                     @Coerce Object blockEntity, CallbackInfo ci) {
        if (TtcGuardRegistry.shouldSuppressNativeClockTick(level, pos)) {
            ci.cancel();
        }
    }
}
