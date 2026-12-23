package dev.otectus.mcaactivities.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.client.gui.ActivitiesButton;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2STtcGameActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenTtcGameScreenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/**
 * Interactive Stoneborn 3x3 Tic-Tac-Toe screen with carved wooden tile cells and 32x32 X/O emblems.
 */
public final class TicTacToeScreen extends Screen {
    private static final int PANEL_W = 228;
    private static final int PANEL_H = 224;

    private S2COpenTtcGameScreenPacket state;
    private int cursor = 4;

    public TicTacToeScreen(S2COpenTtcGameScreenPacket initial) {
        super(Component.translatable("gui.mcaactivities.ttc.tic_tac_toe"));
        this.state = initial;
    }

    public UUID matchId() {
        return state.matchId();
    }

    public void updateState(S2COpenTtcGameScreenPacket next) {
        this.state = next;
        rebuildButtons();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        rebuildButtons();
    }

    private void rebuildButtons() {
        clearWidgets();
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;
        boolean terminal = !GameStatus.ACTIVE.name().equals(state.status());
        boolean canPlay = !terminal && !state.spectator() && state.yourTurn();
        char[] cells = parseCells(state.boardState());

        int gridX = x0 + 53;
        int gridY = y0 + 52;
        int cellSize = 38;
        for (int idx = 0; idx < 9; idx++) {
            final int cell = idx;
            int r = idx / 3;
            int c = idx % 3;
            char ch = cells[idx];
            Component label = ch == '-'
                    ? Component.literal(String.valueOf(idx + 1))
                    : Component.literal(String.valueOf(ch));
            BoardTileButton btn = addRenderableWidget(new BoardTileButton(
                    gridX + c * (cellSize + 3), gridY + r * (cellSize + 3),
                    cellSize, cellSize, label, ch, idx,
                    b -> send(C2STtcGameActionPacket.Action.PLAY, cell)));
            btn.active = canPlay && ch == '-';
        }

        ActivitiesButton resign = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 18, y0 + 192, 92, 20,
                Component.translatable("gui.mcaactivities.chess.resign"),
                ActivitiesTextures.Icon.FLAG_RESIGN,
                b -> send(C2STtcGameActionPacket.Action.RESIGN, -1)));
        resign.active = !terminal && !state.spectator();

        ActivitiesButton rematch = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 118, y0 + 192, 92, 20,
                Component.translatable("gui.mcaactivities.chess.rematch"),
                ActivitiesTextures.Icon.REMATCH,
                b -> send(C2STtcGameActionPacket.Action.REMATCH, -1)));
        rematch.active = terminal && !state.spectator();
    }

    private void send(C2STtcGameActionPacket.Action action, int cell) {
        ActivitiesNetwork.sendToServer(new C2STtcGameActionPacket(
                state.matchId(), "tic_tac_toe", action, cell, state.revision()));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= InputConstants.KEY_1 && keyCode <= InputConstants.KEY_9) {
            int cell = keyCode - InputConstants.KEY_1;
            send(C2STtcGameActionPacket.Action.PLAY, cell);
            return true;
        }
        if (keyCode == InputConstants.KEY_LEFT) { cursor = (cursor + 8) % 9; return true; }
        if (keyCode == InputConstants.KEY_RIGHT) { cursor = (cursor + 1) % 9; return true; }
        if (keyCode == InputConstants.KEY_UP) { cursor = (cursor + 6) % 9; return true; }
        if (keyCode == InputConstants.KEY_DOWN) { cursor = (cursor + 3) % 9; return true; }
        if (keyCode == InputConstants.KEY_RETURN || keyCode == InputConstants.KEY_SPACE) {
            send(C2STtcGameActionPacket.Action.PLAY, cursor);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        ActivitiesTextures.drawBackdropDim(gg, this.width, this.height);
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;
        ActivitiesTextures.drawPanelFrame(gg, x0, y0, PANEL_W, PANEL_H);
        ActivitiesTextures.drawTitleBanner(gg, this.font, x0 + PANEL_W / 2, y0 - 11,
                PANEL_W - 28, this.title, ActivitiesTextures.Icon.TIC_TAC_TOE);

        Component players = Component.translatable("gui.mcaactivities.ttc.ttt_players",
                state.playerOneName(), state.playerTwoName());
        ActivitiesTextures.drawFittedCentered(gg, this.font, players,
                x0 + PANEL_W / 2, y0 + 20, PANEL_W - 24, ActivitiesPalette.TEXT_SECONDARY, true);

        if (!GameStatus.ACTIVE.name().equals(state.status())) {
            Component banner = state.winnerName().isBlank()
                    ? Component.literal(state.endReason())
                    : Component.translatable("gui.mcaactivities.ttc.winner", state.winnerName());
            ActivitiesTextures.drawFittedCentered(gg, this.font, banner,
                    x0 + PANEL_W / 2, y0 + 33, PANEL_W - 24, ActivitiesPalette.POSITIVE_GREEN, true);
        } else {
            Component turnText = state.spectator()
                    ? Component.translatable("gui.mcaactivities.chess.spectator")
                    : Component.translatable(state.yourTurn()
                    ? "gui.mcaactivities.ttc.your_move"
                    : "gui.mcaactivities.ttc.waiting");
            ActivitiesTextures.drawFittedCentered(gg, this.font, turnText,
                    x0 + PANEL_W / 2, y0 + 33, PANEL_W - 24,
                    state.yourTurn() ? ActivitiesPalette.AMBER_ACCENT : ActivitiesPalette.TEXT_MUTED, true);
        }

        ActivitiesTextures.drawWoodFrame(gg, x0 + 47, y0 + 46, 3 * 38 + 18, 3 * 38 + 18);
        RenderSystem.disableBlend();

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private boolean isWinningCell(int idx) {
        int[] win = state.winningCells();
        if (win == null) return false;
        for (int w : win) {
            if (w == idx) return true;
        }
        return false;
    }

    private static char[] parseCells(String raw) {
        char[] out = {'-', '-', '-', '-', '-', '-', '-', '-', '-'};
        if (raw == null) return out;
        String clean = raw.replace("/", "");
        for (int i = 0; i < Math.min(9, clean.length()); i++) {
            out[i] = clean.charAt(i);
        }
        return out;
    }

    private final class BoardTileButton extends Button {
        private final char mark;
        private final int cellIndex;

        BoardTileButton(int x, int y, int width, int height, Component narration,
                        char mark, int cellIndex, OnPress onPress) {
            super(x, y, width, height, narration, onPress, DEFAULT_NARRATION);
            this.mark = mark;
            this.cellIndex = cellIndex;
        }

        @Override
        protected void renderWidget(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            boolean hoveredOrKey = (this.active && isHoveredOrFocused()) || TicTacToeScreen.this.cursor == this.cellIndex;
            ActivitiesTextures.drawTileCell(gg, getX(), getY(), getWidth(), getHeight(), hoveredOrKey && this.active);
            if (TicTacToeScreen.this.isWinningCell(this.cellIndex)) {
                gg.renderOutline(getX(), getY(), getWidth(), getHeight(), ActivitiesPalette.GOLD_HIGHLIGHT);
            } else if (TicTacToeScreen.this.cursor == this.cellIndex) {
                gg.renderOutline(getX() + 1, getY() + 1, getWidth() - 2, getHeight() - 2,
                        ActivitiesPalette.GOLD_HIGHLIGHT);
            }
            if (mark == 'X' || mark == 'x') {
                ActivitiesTextures.drawIcon(gg, ActivitiesTextures.Icon.MARK_X,
                        getX() + 6, getY() + 6, getWidth() - 12);
            } else if (mark == 'O' || mark == 'o') {
                ActivitiesTextures.drawIcon(gg, ActivitiesTextures.Icon.MARK_O,
                        getX() + 6, getY() + 6, getWidth() - 12);
            }
            RenderSystem.disableBlend();
        }
    }
}
