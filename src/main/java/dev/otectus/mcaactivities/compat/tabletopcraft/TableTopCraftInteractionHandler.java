package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.game.TabletopGameManager;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Optional;

/**
 * Allows players to challenge nearby MCA villagers directly from Table Top Craft boards
 * using Shift+Right-Click without interfering with Table Top Craft's native single/PvP clicks.
 */
public final class TableTopCraftInteractionHandler {
    private TableTopCraftInteractionHandler() {}

    public static InteractionResult tryHandleShiftClickBoard(ServerPlayer player, BlockPos pos,
                                                             TableTopCraftBoardBridge bridge,
                                                             TabletopGameManager games) {
        if (player == null || pos == null || !player.isShiftKeyDown() || !bridge.isAvailable()) {
            return InteractionResult.PASS;
        }
        ServerLevel level = player.serverLevel();
        Optional<ResourceLocation> detected = bridge.detectBoardGame(level, pos);
        if (detected.isEmpty()) return InteractionResult.PASS;

        List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, pos, 12.0);
        LivingEntity opponent = nearby.isEmpty() ? null : nearby.get(0);
        String gameId = detected.get().toString();
        if (TabletopGameId.CHESS.equals(gameId)) {
            games.startQuickChessWithPlayer(player, opponent, pos);
            return InteractionResult.SUCCESS;
        }
        if (TabletopGameId.CONNECT_FOUR.equals(gameId)) {
            games.startQuickTtcWithPlayer(player, opponent, pos, "connect_four");
            return InteractionResult.SUCCESS;
        }
        if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) {
            games.startQuickTtcWithPlayer(player, opponent, pos, "tic_tac_toe");
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }
}
