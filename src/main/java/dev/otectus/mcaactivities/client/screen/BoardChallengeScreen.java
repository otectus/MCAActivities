package dev.otectus.mcaactivities.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.client.gui.ActivitiesButton;
import dev.otectus.mcaactivities.client.gui.ActivitiesCheckbox;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SBoardChallengePacket;
import dev.otectus.mcaactivities.network.packets.S2COpenBoardChallengePacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.UUID;

/**
 * World-first board challenge picker opened via Activity Journal right-click or [V] on an idle
 * Table Top Craft or native tabletop board.
 *
 * <p>Displays eligible &amp; ineligible villagers (name, distance, skill tier, refusal reason),
 * First/Second/Random side choice, server-approved difficulty override, optional nearby idle
 * chess clock pairing with side preview, explicit reset confirmation for non-empty boards,
 * and a clearly separated Practice option with no social credit.
 */
public final class BoardChallengeScreen extends Screen {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);
    private static final int PANEL_W = 368;
    private static final int PANEL_H = 248;
    private static final String[] SIDES = {"FIRST", "SECOND", "RANDOM"};
    private static final String[] DIFF_OPTIONS = {"", "BEGINNER", "CASUAL", "SKILLED", "EXPERT"};

    private final S2COpenBoardChallengePacket data;
    private int selectedVillagerIdx = 0;
    private int scrollOffset = 0;
    private int sideIdx = 0;
    private int diffIdx = 0;
    private int clockIdx = -1; // -1 = untimed
    private boolean useExistingPosition;
    private boolean resetConfirmed = false;

    public BoardChallengeScreen(S2COpenBoardChallengePacket data) {
        super(Component.translatable("gui.mcaactivities.challenge.title", data.boardDisplayName()));
        this.data = data;
        this.useExistingPosition = "VALID_SETUP".equals(data.boardStateStatus());
        // Pre-select first eligible villager if available
        for (int i = 0; i < data.villagers().size(); i++) {
            if (data.villagers().get(i).eligible()) {
                this.selectedVillagerIdx = i;
                break;
            }
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        layoutWidgets();
    }

    private boolean needsResetConfirmation() {
        return !"EMPTY".equals(data.boardStateStatus()) && !useExistingPosition;
    }

    private void layoutWidgets() {
        clearWidgets();
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;

        int listX = x0 + 12;
        int listY = y0 + 36;
        int visible = 6;
        List<S2COpenBoardChallengePacket.CandidateVillagerDto> villagers = data.villagers();
        for (int i = 0; i < visible; i++) {
            final int idx = scrollOffset + i;
            if (idx >= villagers.size()) break;
            S2COpenBoardChallengePacket.CandidateVillagerDto v = villagers.get(idx);
            String prefix = v.eligible() ? "" : "! ";
            Component label = Component.literal(prefix + v.name() + " (" + v.distanceBlocks() + "m)");
            addRenderableWidget(ActivitiesButton.tab(
                    listX + 3, listY + 3 + i * 21, 142, 19,
                    label, null, idx == selectedVillagerIdx,
                    b -> {
                        this.selectedVillagerIdx = idx;
                        layoutWidgets();
                    }));
        }

        if (villagers.size() > visible) {
            ActivitiesButton up = addRenderableWidget(ActivitiesButton.iconOnly(
                    listX + 147, listY + 3, 18, 19,
                    Component.translatable("gui.mcaactivities.select.scroll_up"),
                    ActivitiesTextures.Icon.CHEVRON_UP, 10,
                    b -> {
                        scrollOffset = Math.max(0, scrollOffset - 1);
                        layoutWidgets();
                    }));
            up.active = scrollOffset > 0;

            ActivitiesButton down = addRenderableWidget(ActivitiesButton.iconOnly(
                    listX + 147, listY + 3 + (visible - 1) * 21, 18, 19,
                    Component.translatable("gui.mcaactivities.select.scroll_down"),
                    ActivitiesTextures.Icon.CHEVRON_DOWN, 10,
                    b -> {
                        scrollOffset = Math.min(villagers.size() - visible, scrollOffset + 1);
                        layoutWidgets();
                    }));
            down.active = scrollOffset + visible < villagers.size();
        }

        int rx = x0 + 184;
        int rw = PANEL_W - 196;

        // Side choice toggle
        addRenderableWidget(ActivitiesButton.plain(
                rx, y0 + 114, rw, 18,
                Component.translatable("gui.mcaactivities.challenge.side." + SIDES[sideIdx].toLowerCase()),
                b -> {
                    sideIdx = (sideIdx + 1) % SIDES.length;
                    layoutWidgets();
                }));

        // Difficulty override toggle (honors server cap & allowDifficultyOverride)
        ActivitiesButton diffBtn = addRenderableWidget(ActivitiesButton.plain(
                rx, y0 + 135, rw, 18,
                difficultyButtonLabel(),
                b -> {
                    diffIdx = nextAllowedDifficultyIndex(diffIdx);
                    layoutWidgets();
                }));
        diffBtn.active = data.allowDifficultyOverride();

        // Board mode toggle if valid non-empty position exists
        int nextY = y0 + 156;
        if ("VALID_SETUP".equals(data.boardStateStatus())) {
            addRenderableWidget(ActivitiesButton.plain(
                    rx, nextY, rw, 18,
                    Component.translatable(useExistingPosition
                            ? "gui.mcaactivities.challenge.mode_use_pos"
                            : "gui.mcaactivities.challenge.mode_reset"),
                    b -> {
                        useExistingPosition = !useExistingPosition;
                        resetConfirmed = false;
                        layoutWidgets();
                    }));
            nextY += 20;
        }

        // Optional paired chess clock selector
        if (TabletopGameId.CHESS.equals(data.gameId()) && !data.clocks().isEmpty()) {
            addRenderableWidget(ActivitiesButton.plain(
                    rx, nextY, rw, 18,
                    clockButtonLabel(),
                    b -> {
                        clockIdx = nextUsableClockIndex(clockIdx);
                        layoutWidgets();
                    }));
            nextY += 20;
        }

        // Explicit confirmation checkbox before resetting a non-empty/customized board
        if (needsResetConfirmation()) {
            addRenderableWidget(new ActivitiesCheckbox(
                    x0 + 12, y0 + 174, 166, 18,
                    Component.translatable("gui.mcaactivities.challenge.confirm_reset"),
                    resetConfirmed,
                    checked -> {
                        resetConfirmed = checked;
                        layoutWidgets();
                    }));
        }

        // Action bar at bottom
        S2COpenBoardChallengePacket.CandidateVillagerDto chosen =
                (selectedVillagerIdx >= 0 && selectedVillagerIdx < villagers.size())
                        ? villagers.get(selectedVillagerIdx) : null;
        boolean resetOk = !needsResetConfirmation() || resetConfirmed;

        ActivitiesButton challengeBtn = addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 12, y0 + PANEL_H - 28, 148, 20,
                Component.translatable("gui.mcaactivities.challenge.start_villager"),
                ActivitiesTextures.Icon.INVITE,
                b -> {
                    if (chosen == null || !chosen.eligible() || !resetOk) return;
                    C2SBoardChallengePacket.StartMode mode = useExistingPosition
                            ? C2SBoardChallengePacket.StartMode.USE_POSITION
                            : C2SBoardChallengePacket.StartMode.RESET_AND_START;
                    sendChoice(mode, chosen.villagerId());
                }));
        challengeBtn.active = chosen != null && chosen.eligible() && resetOk;

        ActivitiesButton practiceBtn = addRenderableWidget(ActivitiesButton.plain(
                x0 + 166, y0 + PANEL_H - 28, 126, 20,
                Component.translatable("gui.mcaactivities.challenge.start_practice"),
                b -> {
                    if (!resetOk) return;
                    C2SBoardChallengePacket.StartMode mode = useExistingPosition
                            ? C2SBoardChallengePacket.StartMode.PRACTICE_USE_POSITION
                            : C2SBoardChallengePacket.StartMode.PRACTICE_RESET;
                    sendChoice(mode, ZERO_UUID);
                }));
        practiceBtn.active = resetOk;

        addRenderableWidget(ActivitiesButton.plain(
                x0 + 298, y0 + PANEL_H - 28, 58, 20,
                net.minecraft.network.chat.CommonComponents.GUI_CANCEL,
                b -> onClose()));
    }

    private void sendChoice(C2SBoardChallengePacket.StartMode mode, UUID villagerId) {
        boolean pairClock = clockIdx >= 0 && clockIdx < data.clocks().size()
                && !data.clocks().get(clockIdx).alreadyRunning();
        BlockPos clockPos = pairClock ? data.clocks().get(clockIdx).pos() : BlockPos.ZERO;
        ActivitiesNetwork.sendToServer(new C2SBoardChallengePacket(
                data.boardPos(),
                data.gameId(),
                mode,
                villagerId,
                SIDES[sideIdx],
                DIFF_OPTIONS[diffIdx],
                pairClock,
                clockPos,
                resetConfirmed || "EMPTY".equals(data.boardStateStatus())
        ));
        onClose();
    }

    private Component difficultyButtonLabel() {
        if (diffIdx == 0) {
            return Component.translatable("gui.mcaactivities.challenge.diff_default");
        }
        return Component.translatable("gui.mcaactivities.challenge.diff_override", DIFF_OPTIONS[diffIdx]);
    }

    private int nextAllowedDifficultyIndex(int current) {
        int capOrd = difficultyOrdinal(data.maxDifficultyCap());
        for (int step = 1; step <= DIFF_OPTIONS.length; step++) {
            int cand = (current + step) % DIFF_OPTIONS.length;
            if (cand == 0 || difficultyOrdinal(DIFF_OPTIONS[cand]) <= capOrd) {
                return cand;
            }
        }
        return 0;
    }

    private static int difficultyOrdinal(String name) {
        return switch (name == null ? "" : name.toUpperCase()) {
            case "BEGINNER" -> 0;
            case "CASUAL" -> 1;
            case "SKILLED" -> 2;
            default -> 3;
        };
    }

    private int nextUsableClockIndex(int current) {
        List<S2COpenBoardChallengePacket.NearbyClockDto> clocks = data.clocks();
        for (int cand = current + 1; cand < clocks.size(); cand++) {
            if (!clocks.get(cand).alreadyRunning()) return cand;
        }
        return -1;
    }

    private Component clockButtonLabel() {
        if (clockIdx < 0 || clockIdx >= data.clocks().size()) {
            return Component.translatable("gui.mcaactivities.challenge.clock_none");
        }
        S2COpenBoardChallengePacket.NearbyClockDto c = data.clocks().get(clockIdx);
        long wSec = (c.whiteOnLeft() ? c.leftTimeMs() : c.rightTimeMs()) / 1000L;
        long bSec = (c.whiteOnLeft() ? c.rightTimeMs() : c.leftTimeMs()) / 1000L;
        String side = c.whiteOnLeft() ? "W=L" : "W=R";
        return Component.translatable("gui.mcaactivities.challenge.clock_paired",
                side, formatSec(wSec), formatSec(bSec));
    }

    private static String formatSec(long s) {
        return String.format("%d:%02d", s / 60L, s % 60L);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxOffset = Math.max(0, data.villagers().size() - 6);
        int next = Math.max(0, Math.min(maxOffset, scrollOffset + (scrollY < 0 ? 1 : -1)));
        if (next != scrollOffset) {
            scrollOffset = next;
            layoutWidgets();
        }
        return true;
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
                PANEL_W - 28, this.title, iconForGame(data.gameId()));

        ActivitiesTextures.drawFitted(gg, this.font,
                Component.translatable("gui.mcaactivities.challenge.subtitle"),
                x0 + 14, y0 + 21, PANEL_W - 28, ActivitiesPalette.TEXT_SECONDARY, true);

        int listWellW = data.villagers().size() > 6 ? 168 : 148;
        ActivitiesTextures.drawDarkWell(gg, x0 + 12, y0 + 36, listWellW, 132);

        int rx = x0 + 184;
        int rw = PANEL_W - 196;
        ActivitiesTextures.drawParchmentWell(gg, rx, y0 + 36, rw, 74);
        RenderSystem.disableBlend();

        int tx = rx + 6;
        int tw = rw - 12;
        if (data.villagers().isEmpty()) {
            ActivitiesTextures.drawFitted(gg, this.font,
                    Component.translatable("msg.mcaactivities.no_nearby_npc"),
                    tx, y0 + 44, tw, ActivitiesPalette.PARCHMENT_RED, false);
        } else if (selectedVillagerIdx >= 0 && selectedVillagerIdx < data.villagers().size()) {
            S2COpenBoardChallengePacket.CandidateVillagerDto v = data.villagers().get(selectedVillagerIdx);
            ActivitiesTextures.drawFitted(gg, this.font, Component.literal(v.name()),
                    tx, y0 + 42, tw, ActivitiesPalette.PARCHMENT_INK, false);
            ActivitiesTextures.drawFitted(gg, this.font,
                    Component.translatable("gui.mcaactivities.challenge.skill_dist", v.skillTier(), v.distanceBlocks()),
                    tx, y0 + 54, tw, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
            int rCol = v.eligible() ? ActivitiesPalette.PARCHMENT_GREEN : ActivitiesPalette.PARCHMENT_RED;
            int ry = y0 + 67;
            for (FormattedCharSequence line : this.font.split(Component.translatable(v.reasonKey()), tw)) {
                if (ry > y0 + 98) break;
                gg.drawString(this.font, line, tx, ry, rCol, false);
                ry += 9;
            }
        }

        if (!data.setupNoteKey().isBlank()) {
            ActivitiesTextures.drawFitted(gg, this.font, Component.translatable(data.setupNoteKey()),
                    x0 + 14, y0 + 198, PANEL_W - 28, ActivitiesPalette.AMBER_ACCENT, true);
        }

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private static ActivitiesTextures.Icon iconForGame(String gameId) {
        if (TabletopGameId.CHESS.equals(gameId)) return ActivitiesTextures.Icon.CHESS;
        if (TabletopGameId.CONNECT_FOUR.equals(gameId)) return ActivitiesTextures.Icon.CONNECT_FOUR;
        if (TabletopGameId.TIC_TAC_TOE.equals(gameId)) return ActivitiesTextures.Icon.TIC_TAC_TOE;
        return ActivitiesTextures.Icon.JOURNAL;
    }
}
