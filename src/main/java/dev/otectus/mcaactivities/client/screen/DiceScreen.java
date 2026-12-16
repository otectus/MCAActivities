package dev.otectus.mcaactivities.client.screen;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.gui.ActivitiesButton;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.GameStatus;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SDiceActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenDiceScreenPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.UUID;

/**
 * Interactive Stoneborn Tavern Dice match screen with turn controls, scoreboard, and lightweight roll animation.
 */
public final class DiceScreen extends Screen {
    private static final ResourceLocation DICE_TEX =
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "textures/gui/dice_faces.png");

    private static final int PANEL_W = 298;
    private static final int PANEL_H = 218;

    private S2COpenDiceScreenPacket state;
    private int rollAnimTicks = 0;

    private ActivitiesButton rollBtn;
    private ActivitiesButton keepBtn;
    private ActivitiesButton rerollABtn;
    private ActivitiesButton rerollBBtn;
    private ActivitiesButton resignBtn;
    private ActivitiesButton rematchBtn;

    public DiceScreen(S2COpenDiceScreenPacket initial) {
        super(Component.translatable("gui.mcaactivities.dice.title"));
        this.state = initial;
    }

    public UUID matchId() {
        return state.matchId();
    }

    public void updateState(S2COpenDiceScreenPacket next) {
        boolean changed = next.revision() != this.state.revision()
                && (next.dieA() != this.state.dieA() || next.dieB() != this.state.dieB());
        this.state = next;
        if (changed && ActivitiesConfig.CLIENT.enableAnimations.get() && !ActivitiesConfig.CLIENT.reducedMotion.get()) {
            this.rollAnimTicks = 10;
        }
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

    @Override
    public void tick() {
        if (rollAnimTicks > 0) {
            rollAnimTicks--;
        }
    }

    private void rebuildButtons() {
        clearWidgets();
        int x0 = (this.width - PANEL_W) / 2;
        int yBtn = (this.height - PANEL_H) / 2 + 184;

        boolean terminal = !GameStatus.ACTIVE.name().equals(state.status());
        boolean myTurn = !terminal && !state.spectator() && state.yourTurn();
        boolean awaitingRoll = myTurn && "AWAITING_ROLL".equals(state.turnPhase());
        boolean rolled = myTurn && "ROLLED_ONCE".equals(state.turnPhase());

        rollBtn = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 12, yBtn - 24, 88, 20,
                Component.translatable("gui.mcaactivities.dice.roll"),
                ActivitiesTextures.Icon.DICE,
                b -> send(C2SDiceActionPacket.Action.ROLL)));
        rollBtn.active = awaitingRoll;

        int sum = state.dieA() + state.dieB();
        keepBtn = addRenderableWidget(ActivitiesButton.plain(
                x0 + 104, yBtn - 24, 88, 20,
                Component.translatable("gui.mcaactivities.dice.keep", sum),
                b -> send(C2SDiceActionPacket.Action.KEEP)));
        keepBtn.active = rolled;

        rerollABtn = addRenderableWidget(ActivitiesButton.plain(
                x0 + 12, yBtn, 88, 20,
                Component.translatable("gui.mcaactivities.dice.reroll_left"),
                b -> send(C2SDiceActionPacket.Action.REROLL_A)));
        rerollABtn.active = rolled && !state.rerolledThisTurn();

        rerollBBtn = addRenderableWidget(ActivitiesButton.plain(
                x0 + 104, yBtn, 88, 20,
                Component.translatable("gui.mcaactivities.dice.reroll_right"),
                b -> send(C2SDiceActionPacket.Action.REROLL_B)));
        rerollBBtn.active = rolled && !state.rerolledThisTurn();

        resignBtn = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 196, yBtn - 24, 90, 20,
                Component.translatable("gui.mcaactivities.dice.resign"),
                ActivitiesTextures.Icon.FLAG_RESIGN,
                b -> send(C2SDiceActionPacket.Action.RESIGN)));
        resignBtn.active = !terminal && !state.spectator();

        rematchBtn = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 196, yBtn, 90, 20,
                Component.translatable("gui.mcaactivities.dice.rematch"),
                ActivitiesTextures.Icon.REMATCH,
                b -> send(C2SDiceActionPacket.Action.REMATCH)));
        rematchBtn.active = terminal && !state.spectator();
    }

    private void send(C2SDiceActionPacket.Action action) {
        ActivitiesNetwork.sendToServer(new C2SDiceActionPacket(state.matchId(), action, state.revision()));
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == InputConstants.KEY_R && rollBtn != null && rollBtn.active) {
            rollBtn.onPress();
            return true;
        }
        if (keyCode == InputConstants.KEY_K && keepBtn != null && keepBtn.active) {
            keepBtn.onPress();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // The themed panel already draws its own backdrop before rendering widgets.
    @Override
    public void renderBackground(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        ActivitiesTextures.drawBackdropDim(gg, this.width, this.height);
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;

        ActivitiesTextures.drawPanelFrame(gg, x0, y0, PANEL_W, PANEL_H);
        ActivitiesTextures.drawTitleBanner(gg, this.font, x0 + PANEL_W / 2, y0 - 11,
                PANEL_W - 28, this.title, ActivitiesTextures.Icon.DICE);

        Component roundComp = state.tieBreaker()
                ? Component.translatable("gui.mcaactivities.dice.tiebreaker", state.currentRound())
                : Component.translatable("gui.mcaactivities.dice.round", state.currentRound());
        ActivitiesTextures.drawFittedCentered(gg, this.font, roundComp,
                x0 + PANEL_W / 2, y0 + 20, PANEL_W - 24, ActivitiesPalette.TEXT_SECONDARY, true);

        ActivitiesTextures.drawDarkWell(gg, x0 + 82, y0 + 32, 134, 48);
        int dieA = rollAnimTicks > 0 ? 1 + ((rollAnimTicks * 3 + state.dieA()) % 6) : clampDie(state.dieA());
        int dieB = rollAnimTicks > 0 ? 1 + ((rollAnimTicks * 5 + state.dieB()) % 6) : clampDie(state.dieB());
        int diceY = y0 + 36;
        int dAx = x0 + 99;
        int dBx = x0 + 167;

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        gg.blit(DICE_TEX, dAx, diceY, 32, 32, (dieA - 1) * 32.0f, 0.0f, 32, 32, 192, 32);
        gg.blit(DICE_TEX, dBx, diceY, 32, 32, (dieB - 1) * 32.0f, 0.0f, 32, 32, 192, 32);
        RenderSystem.disableBlend();

        Component sumText = state.dieA() > 0
                ? Component.literal("= " + (state.dieA() + state.dieB()))
                : Component.translatable("gui.mcaactivities.dice.ready");
        ActivitiesTextures.drawFittedCentered(gg, this.font, sumText,
                x0 + PANEL_W / 2, y0 + 70, 120, ActivitiesPalette.TITLE_GOLD, true);

        // Scoreboard
        int sy = y0 + 86;
        ActivitiesTextures.drawDarkWell(gg, x0 + 12, sy - 3, PANEL_W - 24, 66);
        List<S2COpenDiceScreenPacket.SeatDto> seats = state.seats();
        for (int i = 0; i < Math.min(4, seats.size()); i++) {
            S2COpenDiceScreenPacket.SeatDto seat = seats.get(i);
            boolean current = i == state.currentSeatIndex() && GameStatus.ACTIVE.name().equals(state.status());
            if (current) {
                gg.fill(x0 + 15, sy, x0 + PANEL_W - 15, sy + 14, 0x44A97A39);
            }
            String marker = current ? "> " : "  ";
            ActivitiesTextures.drawFitted(gg, this.font, Component.literal(marker + seat.name()),
                    x0 + 18, sy + 3, 150,
                    current ? ActivitiesPalette.TITLE_GOLD : ActivitiesPalette.TEXT_PRIMARY, true);
            StringBuilder rounds = new StringBuilder();
            for (int r = 0; r < seat.roundScores().size(); r++) {
                if (r > 0) rounds.append('/');
                rounds.append(seat.roundScores().get(r));
            }
            String right = rounds + "  [" + seat.cumulativeScore() + "]";
            gg.drawString(this.font, right, x0 + PANEL_W - 18 - this.font.width(right), sy + 3,
                    ActivitiesPalette.TEXT_PRIMARY, true);
            sy += 15;
        }

        if (!GameStatus.ACTIVE.name().equals(state.status())) {
            Component banner = state.winnerName().isBlank()
                    ? Component.literal(state.status())
                    : Component.translatable("gui.mcaactivities.dice.winner", state.winnerName(), state.endReason());
            ActivitiesTextures.drawFittedCentered(gg, this.font, banner,
                    x0 + PANEL_W / 2, y0 + 150, PANEL_W - 24, ActivitiesPalette.POSITIVE_GREEN, true);
        } else if (state.spectator()) {
            ActivitiesTextures.drawFittedCentered(gg, this.font,
                    Component.translatable("gui.mcaactivities.chess.spectator"),
                    x0 + PANEL_W / 2, y0 + 150, PANEL_W - 24, ActivitiesPalette.AMBER_ACCENT, true);
        }
        RenderSystem.disableBlend();

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private static int clampDie(int v) {
        return Math.max(1, Math.min(6, v));
    }
}
