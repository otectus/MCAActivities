package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.game.TabletopGameManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;

/**
 * NeoForge 1.21.1 placeholder for external Table Top Craft board Shift+Right-Click handling.
 * Upstream Table Top Craft has no NeoForge 1.21.1 release, so this cleanly yields {@link InteractionResult#PASS}.
 */
public final class TableTopCraftInteractionHandler {
    private TableTopCraftInteractionHandler() {}

    public static InteractionResult tryHandleShiftClickBoard(ServerPlayer player, BlockPos pos,
                                                             TableTopCraftBoardBridge bridge,
                                                             TabletopGameManager games) {
        return InteractionResult.PASS;
    }
}
