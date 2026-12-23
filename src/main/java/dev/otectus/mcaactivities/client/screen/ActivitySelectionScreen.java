package dev.otectus.mcaactivities.client.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.client.gui.ActivitiesButton;
import dev.otectus.mcaactivities.client.gui.ActivitiesCheckbox;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.core.lifecycle.PersonalityNormalizer;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SInvitationActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenActivitySelectionPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Stoneborn invitation screen displaying villager interests, suitability feedback, location choice, and group guests.
 */
public final class ActivitySelectionScreen extends Screen {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private static final int PANEL_W = 354;
    private static final int PANEL_H = 236;
    private static final String[] SIDES = {"FIRST", "SECOND", "RANDOM"};
    private static final String[] DIFFS = {"", "BEGINNER", "CASUAL", "SKILLED", "EXPERT"};

    private final S2COpenActivitySelectionPacket data;
    private int selectedIdx = 0;
    private int scrollOffset = 0;
    private boolean usePlayerLocation = false;
    private int sideIdx = 0;
    private int diffIdx = 0;
    private final Set<UUID> extraGuests = new LinkedHashSet<>();

    public ActivitySelectionScreen(S2COpenActivitySelectionPacket data) {
        super(Component.translatable("gui.mcaactivities.select.title", data.targetNpcName()));
        this.data = data;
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

    private void layoutWidgets() {
        clearWidgets();
        int x0 = (this.width - PANEL_W) / 2;
        int y0 = (this.height - PANEL_H) / 2;

        int listX = x0 + 12;
        int listY = y0 + 38;
        int visible = 7;
        List<S2COpenActivitySelectionPacket.OptionDto> opts = data.options();
        for (int i = 0; i < visible; i++) {
            final int optIdx = scrollOffset + i;
            if (optIdx >= opts.size()) break;
            S2COpenActivitySelectionPacket.OptionDto opt = opts.get(optIdx);
            Component label = (opt.eligible() ? Component.empty() : Component.literal("! "))
                    .append(Component.translatable(opt.titleKey()));
            addRenderableWidget(ActivitiesButton.tab(
                    listX + 3, listY + 3 + i * 21, 138, 19,
                    label, null, optIdx == selectedIdx,
                    b -> {
                        this.selectedIdx = optIdx;
                        layoutWidgets();
                    }));
        }

        if (opts.size() > visible) {
            ActivitiesButton up = addRenderableWidget(ActivitiesButton.iconOnly(
                    listX + 144, listY + 3, 18, 19,
                    Component.translatable("gui.mcaactivities.select.scroll_up"),
                    ActivitiesTextures.Icon.CHEVRON_UP, 10,
                    b -> {
                        scrollOffset = Math.max(0, scrollOffset - 1);
                        layoutWidgets();
                    }));
            up.active = scrollOffset > 0;

            ActivitiesButton down = addRenderableWidget(ActivitiesButton.iconOnly(
                    listX + 144, listY + 3 + (visible - 1) * 21, 18, 19,
                    Component.translatable("gui.mcaactivities.select.scroll_down"),
                    ActivitiesTextures.Icon.CHEVRON_DOWN, 10,
                    b -> {
                        scrollOffset = Math.min(opts.size() - visible, scrollOffset + 1);
                        layoutWidgets();
                    }));
            down.active = scrollOffset + visible < opts.size();
        }

        S2COpenActivitySelectionPacket.OptionDto cur = selectedIdx >= 0 && selectedIdx < opts.size() ? opts.get(selectedIdx) : null;
        int rx = x0 + 178;
        int ry = y0 + 132;

        if (cur != null && cur.isTabletopGame()) {
            addRenderableWidget(ActivitiesButton.plain(
                    rx, y0 + 132, 162, 18,
                    Component.translatable("gui.mcaactivities.challenge.side." + SIDES[sideIdx].toLowerCase()),
                    b -> {
                        sideIdx = (sideIdx + 1) % SIDES.length;
                        layoutWidgets();
                    }));
            ActivitiesButton diffBtn = addRenderableWidget(ActivitiesButton.plain(
                    rx, y0 + 153, 162, 18,
                    diffIdx == 0
                            ? Component.translatable("gui.mcaactivities.challenge.diff_default")
                            : Component.translatable("gui.mcaactivities.challenge.diff_override", DIFFS[diffIdx]),
                    b -> {
                        int capOrd = diffOrd(data.maxDifficultyCap());
                        for (int step = 1; step <= DIFFS.length; step++) {
                            int cand = (diffIdx + step) % DIFFS.length;
                            if (cand == 0 || diffOrd(DIFFS[cand]) <= capOrd) {
                                diffIdx = cand;
                                break;
                            }
                        }
                        layoutWidgets();
                    }));
            diffBtn.active = data.allowDifficultyOverride();
        } else if (cur != null && cur.supportsGroup() && !data.nearbyNpcs().isEmpty()) {
            for (int i = 0; i < Math.min(2, data.nearbyNpcs().size()); i++) {
                S2COpenActivitySelectionPacket.NearbyNpcDto guest = data.nearbyNpcs().get(i);
                addRenderableWidget(new ActivitiesCheckbox(
                        rx, ry + i * 20, 162, 18,
                        Component.translatable("gui.mcaactivities.select.extra_guest", guest.name()),
                        extraGuests.contains(guest.id()),
                        checked -> {
                            if (checked) extraGuests.add(guest.id());
                            else extraGuests.remove(guest.id());
                        }));
            }
        }

        addRenderableWidget(ActivitiesButton.plain(
                rx, y0 + 176, 162, 18,
                Component.translatable(usePlayerLocation ? "gui.mcaactivities.select.here" : "gui.mcaactivities.select.discovered"),
                b -> {
                    usePlayerLocation = !usePlayerLocation;
                    layoutWidgets();
                }));

        ActivitiesButton inviteBtn = addRenderableWidget(ActivitiesButton.withIcon(
                rx, y0 + 199, 162, 20,
                Component.translatable("gui.mcaactivities.select.invite"),
                ActivitiesTextures.Icon.INVITE,
                b -> {
                    if (cur != null) {
                        ActivitiesNetwork.sendToServer(new C2SInvitationActionPacket(
                                C2SInvitationActionPacket.Action.SEND,
                                ZERO_UUID,
                                data.targetNpcId(),
                                cur.activityId(),
                                usePlayerLocation,
                                0L,
                                List.copyOf(extraGuests),
                                cur.isTabletopGame() ? SIDES[sideIdx] : "FIRST",
                                cur.isTabletopGame() ? DIFFS[diffIdx] : ""
                        ));
                        onClose();
                    }
                }));
        inviteBtn.active = cur != null;
    }

    private static int diffOrd(String name) {
        return switch (name == null ? "" : name.toUpperCase()) {
            case "BEGINNER" -> 0;
            case "CASUAL" -> 1;
            case "SKILLED" -> 2;
            default -> 3;
        };
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int maxOffset = Math.max(0, data.options().size() - 7);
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
                PANEL_W - 28, this.title, ActivitiesTextures.Icon.INVITE);

        String sub = localizePersonality(data.personalityLabel());
        if (!data.discoveredInterests().isEmpty()) {
            String interests = String.join(", ", data.discoveredInterests().stream()
                    .limit(3)
                    .map(k -> Component.translatable(k.startsWith("interest.") ? k : "interest.mcaactivities." + k).getString())
                    .toList());
            sub = sub.isBlank() ? interests : (sub + " • " + interests);
        }
        ActivitiesTextures.drawFitted(gg, this.font, Component.literal(sub),
                x0 + 14, y0 + 21, PANEL_W - 28, ActivitiesPalette.TEXT_SECONDARY, true);

        int listWellW = data.options().size() > 7 ? 166 : 144;
        ActivitiesTextures.drawDarkWell(gg, x0 + 12, y0 + 38, listWellW, 152);

        if (selectedIdx >= 0 && selectedIdx < data.options().size()) {
            S2COpenActivitySelectionPacket.OptionDto cur = data.options().get(selectedIdx);
            int rx = x0 + 178;
            int rw = PANEL_W - 190;
            ActivitiesTextures.drawParchmentWell(gg, rx, y0 + 38, rw, 88);
            RenderSystem.disableBlend();

            int tx = rx + 6;
            int tw = rw - 12;
            ActivitiesTextures.drawFitted(gg, this.font, Component.translatable(cur.titleKey()),
                    tx, y0 + 44, tw, ActivitiesPalette.PARCHMENT_INK, false);
            int dy = y0 + 57;
            for (FormattedCharSequence line : this.font.split(Component.translatable(cur.descriptionKey()), tw)) {
                if (dy > y0 + 82) break;
                gg.drawString(this.font, line, tx, dy, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
                dy += 9;
            }
            Component spot = cur.locationSummary().isBlank()
                    ? Component.translatable("gui.mcaactivities.select.nearby")
                    : Component.literal(cur.locationSummary());
            Component spotLine = (cur.isTabletopGame() && !cur.skillLabel().isBlank())
                    ? Component.translatable("gui.mcaactivities.select.spot_skill", spot, cur.skillLabel())
                    : Component.translatable("gui.mcaactivities.select.spot", spot);
            ActivitiesTextures.drawFitted(gg, this.font, spotLine,
                    tx, y0 + 91, tw, ActivitiesPalette.PARCHMENT_INK_MUTED, false);
            if (!cur.reasonKey().isBlank()) {
                int col = cur.eligible() ? ActivitiesPalette.PARCHMENT_GREEN : ActivitiesPalette.PARCHMENT_RED;
                int ryy = y0 + 103;
                for (FormattedCharSequence line : this.font.split(Component.translatable(cur.reasonKey()), tw)) {
                    if (ryy > y0 + 118) break;
                    gg.drawString(this.font, line, tx, ryy, col, false);
                    ryy += 9;
                }
            }
        }
        RenderSystem.disableBlend();

        super.render(gg, mouseX, mouseY, partialTick);
    }

    private static String localizePersonality(String raw) {
        String norm = PersonalityNormalizer.normalize(raw);
        if (norm.isEmpty()) return "";
        String mcaKey = "personality." + norm;
        if (I18n.exists(mcaKey)) {
            return Component.translatable(mcaKey).getString();
        }
        return PersonalityNormalizer.displayFallback(norm);
    }
}
