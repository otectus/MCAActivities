package dev.otectus.mcaactivities.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.client.gui.ActivitiesButton;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket;
import dev.otectus.mcaactivities.network.packets.C2SInvitationActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenJournalPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.UUID;

/**
 * Stoneborn social activity journal with Invitations, Known Interests, Shared Memories, and Recent Games.
 */
public final class ActivityJournalScreen extends Screen {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private static final int PANEL_W = 368;
    private static final int PANEL_H = 236;

    private S2COpenJournalPacket data;
    private int tab = 0;
    private int scroll = 0;

    public ActivityJournalScreen(S2COpenJournalPacket initial) {
        super(Component.translatable("gui.mcaactivities.journal.title"));
        this.data = initial;
    }

    public void updateState(S2COpenJournalPacket next) {
        this.data = next;
        clampScroll();
        layoutWidgets();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        super.init();
        clampScroll();
        layoutWidgets();
    }

    private int totalItemsForTab() {
        return switch (tab) {
            case 0 -> data.invitations().size();
            case 1 -> data.knownInterests().size();
            case 2 -> data.experiences().size();
            default -> data.matchHistory().size();
        };
    }

    private int visibleCapacityForTab() {
        return switch (tab) {
            case 0 -> 4;
            case 1 -> 7;
            default -> 6;
        };
    }

    private int maxScroll() {
        return Math.max(0, totalItemsForTab() - visibleCapacityForTab());
    }

    private void clampScroll() {
        this.scroll = Math.max(0, Math.min(maxScroll(), this.scroll));
    }

    private void layoutWidgets() {
        clearWidgets();
        clampScroll();
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;

        String[] tabKeys = {
                "gui.mcaactivities.journal.tab.invitations",
                "gui.mcaactivities.journal.tab.interests",
                "gui.mcaactivities.journal.tab.memories",
                "gui.mcaactivities.journal.tab.games"
        };
        ActivitiesTextures.Icon[] tabIcons = {
                ActivitiesTextures.Icon.INVITE,
                ActivitiesTextures.Icon.QUILL,
                ActivitiesTextures.Icon.JOURNAL,
                ActivitiesTextures.Icon.CHESS
        };
        for (int i = 0; i < 4; i++) {
            final int t = i;
            ActivitiesButton tb = addRenderableWidget(ActivitiesButton.tab(
                    x0 + 12 + i * 87, y0 + 20, 84, 18,
                    Component.translatable(tabKeys[i]),
                    tabIcons[i], t == tab,
                    b -> {
                        this.tab = t;
                        this.scroll = 0;
                        layoutWidgets();
                    }));
            tb.active = (t != tab);
        }

        if (tab == 0) {
            List<S2COpenJournalPacket.InvitationDto> invs = data.invitations();
            int wellY = y0 + 44;
            for (int i = 0; i < 4; i++) {
                int idx = scroll + i;
                if (idx >= invs.size()) break;
                S2COpenJournalPacket.InvitationDto inv = invs.get(idx);
                int ry = wellY + 6 + i * 37;
                if ("PENDING".equals(inv.state())) {
                    addRenderableWidget(ActivitiesButton.plain(
                            x0 + PANEL_W - 166, ry + 14, 44, 16,
                            Component.translatable("gui.mcaactivities.journal.accept"),
                            b -> sendInv(C2SInvitationActionPacket.Action.ACCEPT, inv)));
                    addRenderableWidget(ActivitiesButton.plain(
                            x0 + PANEL_W - 119, ry + 14, 44, 16,
                            Component.translatable("gui.mcaactivities.journal.postpone"),
                            b -> sendInv(C2SInvitationActionPacket.Action.POSTPONE, inv)));
                    addRenderableWidget(ActivitiesButton.plain(
                            x0 + PANEL_W - 72, ry + 14, 46, 16,
                            Component.translatable("gui.mcaactivities.journal.decline"),
                            b -> sendInv(C2SInvitationActionPacket.Action.DECLINE, inv)));
                } else if ("POSTPONED".equals(inv.state())) {
                    addRenderableWidget(ActivitiesButton.plain(
                            x0 + PANEL_W - 119, ry + 14, 44, 16,
                            Component.translatable("gui.mcaactivities.journal.accept"),
                            b -> sendInv(C2SInvitationActionPacket.Action.ACCEPT, inv)));
                    addRenderableWidget(ActivitiesButton.plain(
                            x0 + PANEL_W - 72, ry + 14, 46, 16,
                            Component.translatable("gui.mcaactivities.journal.decline"),
                            b -> sendInv(C2SInvitationActionPacket.Action.DECLINE, inv)));
                } else if ("ACCEPTED".equals(inv.state())) {
                    addRenderableWidget(ActivitiesButton.plain(
                            x0 + PANEL_W - 76, ry + 14, 50, 16,
                            Component.translatable("gui.mcaactivities.journal.cancel"),
                            b -> sendInv(C2SInvitationActionPacket.Action.CANCEL, inv)));
                }
            }
        }

        addRenderableWidget(ActivitiesButton.withIcon(
                x0 + 12, y0 + PANEL_H - 27, 152, 18,
                Component.translatable("gui.mcaactivities.journal.leave"),
                ActivitiesTextures.Icon.FLAG_RESIGN,
                b -> {
                    ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                            C2SActivityControlPacket.Action.LEAVE_CURRENT, ZERO_UUID));
                    onClose();
                }));

        addRenderableWidget(ActivitiesButton.plain(
                x0 + PANEL_W - 76, y0 + PANEL_H - 27, 64, 18,
                net.minecraft.network.chat.CommonComponents.GUI_DONE,
                b -> onClose()));
    }

    private static void sendInv(C2SInvitationActionPacket.Action action, S2COpenJournalPacket.InvitationDto inv) {
        ActivitiesNetwork.sendToServer(new C2SInvitationActionPacket(
                action, inv.invitationId(), ZERO_UUID, inv.activityId(), false,
                action == C2SInvitationActionPacket.Action.POSTPONE ? 2400L : 0L, List.of()));
        ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                C2SActivityControlPacket.Action.REQUEST_JOURNAL, ZERO_UUID));
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int next = Math.max(0, Math.min(maxScroll(), scroll + (scrollY < 0 ? 1 : -1)));
        if (next != scroll) {
            scroll = next;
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
                PANEL_W - 28, this.title, ActivitiesTextures.Icon.JOURNAL);

        int wellX = x0 + 12;
        int wellY = y0 + 44;
        int wellW = PANEL_W - 24;
        int wellH = PANEL_H - 77;
        ActivitiesTextures.drawParchmentWell(gg, wellX, wellY, wellW, wellH);

        boolean hasScroll = maxScroll() > 0;
        int contentMaxW = wellW - (hasScroll ? 28 : 16);
        int textX = wellX + 8;
        int contentY = wellY + 6;
        RenderSystem.disableBlend();

        if (tab == 0) {
            List<S2COpenJournalPacket.InvitationDto> invs = data.invitations();
            if (invs.isEmpty()) {
                ActivitiesTextures.drawFitted(gg, this.font,
                        Component.translatable("gui.mcaactivities.journal.empty.invitations"),
                        textX, contentY + 8, contentMaxW, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
            } else {
                int end = Math.min(invs.size(), scroll + 4);
                for (int idx = scroll; idx < end; idx++) {
                    int i = idx - scroll;
                    S2COpenJournalPacket.InvitationDto inv = invs.get(idx);
                    int ry = contentY + i * 37;
                    if (i > 0) {
                        gg.fill(textX, ry - 2, wellX + wellW - (hasScroll ? 20 : 8), ry - 1, 0x445A3E1A);
                    }
                    String head = Component.translatable(inv.titleKey()).getString() + " — " + inv.senderName();
                    ActivitiesTextures.drawFitted(gg, this.font, Component.literal(head),
                            textX, ry + 3, contentMaxW, ActivitiesPalette.PARCHMENT_INK, false);
                    int detailMaxW = ("PENDING".equals(inv.state()) || "POSTPONED".equals(inv.state()))
                            ? Math.max(40, contentMaxW - 150)
                            : ("ACCEPTED".equals(inv.state()) ? Math.max(40, contentMaxW - 60) : contentMaxW);
                    ActivitiesTextures.drawFitted(gg, this.font,
                            Component.literal(inv.state() + " @ " + inv.locationName()),
                            textX, ry + 16, detailMaxW, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
                }
            }
        } else if (tab == 1) {
            List<S2COpenJournalPacket.InterestDto> list = data.knownInterests();
            if (list.isEmpty()) {
                ActivitiesTextures.drawFitted(gg, this.font,
                        Component.translatable("gui.mcaactivities.journal.empty.interests"),
                        textX, contentY + 8, contentMaxW, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
            } else {
                int end = Math.min(list.size(), scroll + 7);
                for (int idx = scroll; idx < end; idx++) {
                    int i = idx - scroll;
                    S2COpenJournalPacket.InterestDto it = list.get(idx);
                    int ry = contentY + i * 20;
                    if (i > 0) {
                        gg.fill(textX, ry - 1, wellX + wellW - (hasScroll ? 20 : 8), ry, 0x335A3E1A);
                    }
                    String axisKey = it.axis().startsWith("interest.") ? it.axis() : "interest.mcaactivities." + it.axis();
                    String line = it.npcName() + ": " + Component.translatable(it.qualitativeKey()).getString()
                            + " " + Component.translatable(axisKey).getString();
                    ActivitiesTextures.drawFitted(gg, this.font, Component.literal(line),
                            textX, ry + 4, contentMaxW, ActivitiesPalette.PARCHMENT_INK, false);
                }
            }
        } else if (tab == 2) {
            List<S2COpenJournalPacket.ExperienceDto> list = data.experiences();
            if (list.isEmpty()) {
                ActivitiesTextures.drawFitted(gg, this.font,
                        Component.translatable("gui.mcaactivities.journal.empty.memories"),
                        textX, contentY + 8, contentMaxW, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
            } else {
                int end = Math.min(list.size(), scroll + 6);
                for (int idx = scroll; idx < end; idx++) {
                    int i = idx - scroll;
                    S2COpenJournalPacket.ExperienceDto ex = list.get(idx);
                    int ry = contentY + i * 23;
                    if (i > 0) {
                        gg.fill(textX, ry - 1, wellX + wellW - (hasScroll ? 20 : 8), ry, 0x335A3E1A);
                    }
                    Component summary = Component.translatable("gui.mcaactivities.journal.day",
                            ex.worldDay(), Component.translatable(ex.summaryKey()));
                    if (ex.occurrences() > 1) {
                        summary = summary.copy().append(Component.translatable(
                                "gui.mcaactivities.journal.count_suffix", ex.occurrences()));
                    }
                    ActivitiesTextures.drawFitted(gg, this.font, summary,
                            textX, ry + 4, contentMaxW, ActivitiesPalette.PARCHMENT_INK, false);
                }
            }
        } else {
            List<S2COpenJournalPacket.MatchSummaryDto> list = data.matchHistory();
            if (list.isEmpty()) {
                ActivitiesTextures.drawFitted(gg, this.font,
                        Component.translatable("gui.mcaactivities.journal.empty.games"),
                        textX, contentY + 8, contentMaxW, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
            } else {
                int end = Math.min(list.size(), scroll + 6);
                for (int idx = scroll; idx < end; idx++) {
                    int i = idx - scroll;
                    S2COpenJournalPacket.MatchSummaryDto m = list.get(idx);
                    int ry = contentY + i * 23;
                    if (i > 0) {
                        gg.fill(textX, ry - 1, wellX + wellW - (hasScroll ? 20 : 8), ry, 0x335A3E1A);
                    }
                    String label = (m.sidesText() != null && !m.sidesText().isBlank() ? m.sidesText() : m.participants())
                            + " — " + m.outcomeText();
                    if (m.count() > 0) {
                        label += " (" + m.count() + " moves" + (m.elapsedSeconds() > 0 ? ", " + m.elapsedSeconds() + "s" : "") + ")";
                    }
                    ActivitiesTextures.drawFitted(gg, this.font, Component.literal(label),
                            textX, ry + 4, contentMaxW, ActivitiesPalette.PARCHMENT_INK, false);
                }
            }
        }

        ActivitiesTextures.drawScrollbar(gg, wellX + wellW - 16, wellY + 4, wellH - 8,
                scroll, visibleCapacityForTab(), totalItemsForTab());
        RenderSystem.disableBlend();

        super.render(gg, mouseX, mouseY, partialTick);
    }
}
