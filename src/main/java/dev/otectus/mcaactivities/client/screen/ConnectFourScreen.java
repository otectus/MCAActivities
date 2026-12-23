package dev.otectus.mcaactivities.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.client.gui.ActivitiesButton;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2STtcGameActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenTtcGameScreenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.UUID;

/**
 * Interactive Stoneborn 7x6 Four-in-a-Row screen on carved walnut/oak with gold and crimson medallions.
 */
public final class ConnectFourScreen extends Screen {
    private static final int PANEL_W = 252;
    private static final int PANEL_H = 232;

    private S2COpenTtcGameScreenPacket state;

    public ConnectFourScreen(S2COpenTtcGameScreenPacket initial) {
        super(Component.translatable("gui.mcaactivities.ttc.connect_four"));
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
        String[] cols = parseColumns(state.boardState());

        int gx = x0 + 28;
        for (int c = 0; c < 7; c++) {
            final int col = c;
            boolean colFull = cols[c].length() >= 6 && cols[c].charAt(5) != '-';
            ActivitiesButton dropBtn = addRenderableWidget(ActivitiesButton.plain(
                    gx + c * 28 + 1, y0 + 46, 24, 16,
                    Component.literal(String.valueOf(c + 1)),
                    b -> send(C2STtcGameActionPacket.Action.PLAY, col)));
            dropBtn.active = canPlay && !colFull;
        }

        ActivitiesButton resign = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 24, y0 + 202, 96, 18,
                Component.translatable("gui.mcaactivities.chess.resign"),
                ActivitiesTextures.Icon.FLAG_RESIGN,
                b -> send(C2STtcGameActionPacket.Action.RESIGN, -1)));
        resign.active = !terminal && !state.spectator();

        ActivitiesButton rematch = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 132, y0 + 202, 96, 18,
                Component.translatable("gui.mcaactivities.chess.rematch"),
                ActivitiesTextures.Icon.REMATCH,
                b -> send(C2STtcGameActionPacket.Action.REMATCH, -1)));
        rematch.active = terminal && !state.spectator();
    }

    private void send(C2STtcGameActionPacket.Action action, int col) {
        ActivitiesNetwork.sendToServer(new C2STtcGameActionPacket(
                state.matchId(), "connect_four", action, col, state.revision()));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode >= InputConstants.KEY_1 && keyCode <= InputConstants.KEY_7) {
            send(C2STtcGameActionPacket.Action.PLAY, keyCode - InputConstants.KEY_1);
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
                PANEL_W - 28, this.title, ActivitiesTextures.Icon.CONNECT_FOUR);

        Component players = Component.translatable("gui.mcaactivities.ttc.players",
                state.playerOneName(), state.playerTwoName());
        ActivitiesTextures.drawFittedCentered(gg, this.font, players,
                x0 + PANEL_W / 2, y0 + 20, PANEL_W - 24, ActivitiesPalette.TEXT_SECONDARY, true);

        if (!GameStatus.ACTIVE.name().equals(state.status())) {
            Component banner = state.winnerName().isBlank()
                    ? Component.literal(state.endReason())
                    : Component.translatable("gui.mcaactivities.ttc.winner", state.winnerName());
            ActivitiesTextures.drawFittedCentered(gg, this.font, banner,
                    x0 + PANEL_W / 2, y0 + 32, PANEL_W - 24, ActivitiesPalette.POSITIVE_GREEN, true);
        } else {
            Component turn = state.spectator()
                    ? Component.translatable("gui.mcaactivities.chess.spectator")
                    : Component.translatable(state.yourTurn()
                    ? "gui.mcaactivities.ttc.pick_column"
                    : "gui.mcaactivities.ttc.waiting");
            ActivitiesTextures.drawFittedCentered(gg, this.font, turn,
                    x0 + PANEL_W / 2, y0 + 32, PANEL_W - 24,
                    state.yourTurn() ? ActivitiesPalette.AMBER_ACCENT : ActivitiesPalette.TEXT_MUTED, true);
        }

        String[] cols = parseColumns(state.boardState());
        boolean cb = ActivitiesConfig.CLIENT.colorBlindMoveIndicators.get();
        int gx = x0 + 28;
        int gy = y0 + 67;
        ActivitiesTextures.drawWoodFrame(gg, gx - 5, gy - 4, 7 * 28 + 8, 6 * 21 + 8);
        for (int c = 0; c < 7; c++) {
            String colStr = cols[c];
            for (int r = 0; r < 6; r++) {
                int vr = 5 - r;
                int cx = gx + c * 28 + 3;
                int cy = gy + vr * 21 + 1;
                char ch = r < colStr.length() ? colStr.charAt(r) : '-';
                ActivitiesTextures.Icon tokenIcon = ch == 'g'
                        ? ActivitiesTextures.Icon.TOKEN_GOLD
                        : (ch == 'i' ? ActivitiesTextures.Icon.TOKEN_CRIMSON : ActivitiesTextures.Icon.TOKEN_EMPTY);
                ActivitiesTextures.drawIcon(gg, tokenIcon, cx, cy, 19);
                int cellCode = c * 6 + r;
                if (isWinningCell(cellCode)) {
                    RenderSystem.disableBlend();
                    gg.renderOutline(cx - 1, cy - 1, 21, 21, ActivitiesPalette.GOLD_HIGHLIGHT);
                }
                if (cb && ch != '-') {
                    RenderSystem.disableBlend();
                    gg.drawString(this.font, ch == 'g' ? "G" : "C",
                            cx + 6, cy + 6,
                            ch == 'g' ? ActivitiesPalette.PARCHMENT_INK : ActivitiesPalette.TEXT_PRIMARY, false);
                }
            }
        }
        RenderSystem.disableBlend();

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private boolean isWinningCell(int code) {
        int[] win = state.winningCells();
        if (win == null) return false;
        for (int w : win) {
            if (w == code) return true;
        }
        return false;
    }

    private static String[] parseColumns(String raw) {
        String[] out = {"------", "------", "------", "------", "------", "------", "------"};
        if (raw == null) return out;
        String[] parts = raw.split("/");
        for (int i = 0; i < Math.min(7, parts.length); i++) {
            out[i] = parts[i];
        }
        return out;
    }
}
