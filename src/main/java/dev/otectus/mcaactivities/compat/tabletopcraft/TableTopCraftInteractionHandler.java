package dev.otectus.mcaactivities.compat.tabletopcraft;

import dev.otectus.mcaactivities.game.BoardReservationService;
import dev.otectus.mcaactivities.game.TabletopGameManager;
import dev.otectus.mcaactivities.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Server-side world interaction router for placed Table Top Craft boards and clocks.
 *
 * <p>Preserves ordinary TTC free play, Shift+Right-Click chess settings, Connect Four &amp;
 * Tic-Tac-Toe shift resets, dyeing, human PvP, and unpaired clocks on every unreserved position.
 * Only intercepts:
 * <ol>
 *   <li>Boards and clocks actively reserved by an Activities match or invitation.</li>
 *   <li>Explicit Activity Journal right-click on an idle compatible board (opens the Board Challenge picker).</li>
 * </ol>
 */
public final class TableTopCraftInteractionHandler {
    private TableTopCraftInteractionHandler() {}

    public static InteractionResult handleRightClickBlock(ServerPlayer player,
                                                          BlockPos pos,
                                                          Direction hitFace,
                                                          Vec3 hitLocation,
                                                          InteractionHand hand,
                                                          TableTopCraftBoardBridge bridge,
                                                          TabletopGameManager games) {
        if (player == null || pos == null || bridge == null || games == null) {
            return InteractionResult.PASS;
        }
        ServerLevel level = player.serverLevel();
        BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(level, pos);

        // 1. Reserved physical board: cancel BOTH hands so offhand never leaks through to native TTC.
        Optional<BoardReservationService.Reservation> boardRes = games.reservations().getByBoard(key);
        if (boardRes.isPresent()) {
            if (hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.CONSUME;
            }
            return games.handlePhysicalBoardClick(player, pos, hitFace, hitLocation, boardRes.get());
        }

        // 2. Reserved paired chess clock: prevent unauthorized pause/reset/button press during match.
        Optional<BoardReservationService.Reservation> clockRes = games.reservations().getByClock(key);
        if (clockRes.isPresent()) {
            if (hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.CONSUME;
            }
            return games.handlePairedClockClick(player, pos, clockRes.get());
        }

        // 3. Unreserved board: ONLY an explicit Activity Journal right-click (not sneaking) opens the picker.
        // Normal clicks, Shift+Right-Click settings/resets, dyeing, and human PvP pass straight through to TTC!
        if (hand != InteractionHand.MAIN_HAND || player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getMainHandItem();
        if (held.isEmpty() || !held.is(ModItems.ACTIVITY_JOURNAL.get())) {
            return InteractionResult.PASS;
        }
        Optional<ResourceLocation> detected = bridge.detectBoardGame(level, pos);
        if (detected.isEmpty()) {
            return InteractionResult.PASS;
        }
        games.openBoardChallengeScreen(player, pos);
        return InteractionResult.SUCCESS;
    }
}
