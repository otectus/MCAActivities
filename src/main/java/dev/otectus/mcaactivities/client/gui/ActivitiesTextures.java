package dev.otectus.mcaactivities.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.McaActivitiesMod;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import javax.annotation.Nullable;

/** Stoneborn atlas bindings, title banners, wells, scrollbars, and 32x32 icon rendering for MCA: Activities. */
public final class ActivitiesTextures {

    public static final ResourceLocation UI_SHEET =
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "textures/gui/stoneborn_ui.png");
    public static final ResourceLocation ICONS_ATLAS =
            ResourceLocation.fromNamespaceAndPath(McaActivitiesMod.MOD_ID, "textures/gui/icons.png");

    public static final int UI_SIZE = 256;
    public static final int ICONS_W = 256;
    public static final int ICONS_H = 128;
    public static final int ICON_CELL = 32;

    public enum Icon {
        JOURNAL(0, 0),
        CHESS(1, 0),
        DICE(2, 0),
        CONNECT_FOUR(3, 0),
        TIC_TAC_TOE(4, 0),
        CHEVRON_UP(5, 0),
        CHEVRON_DOWN(6, 0),
        INVITE(7, 0),
        TOKEN_GOLD(0, 1),
        TOKEN_CRIMSON(1, 1),
        TOKEN_EMPTY(2, 1),
        MARK_X(3, 1),
        MARK_O(4, 1),
        FLAG_RESIGN(5, 1),
        REMATCH(6, 1),
        QUILL(7, 1);

        public final int col;
        public final int row;

        Icon(int col, int row) {
            this.col = col;
            this.row = row;
        }
    }

    private ActivitiesTextures() {}

    public static void drawBackdropDim(GuiGraphics gg, int width, int height) {
        gg.fillGradient(0, 0, width, height, 0xB80B0907, 0xCC080605);
    }

    public static void drawPanelFrame(GuiGraphics gg, int x, int y, int width, int height) {
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 0, 0, 48, 48, 10, x, y, width, height);
    }

    public static void drawParchmentWell(GuiGraphics gg, int x, int y, int width, int height) {
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 56, 0, 48, 48, 8, x, y, width, height);
    }

    public static void drawDarkWell(GuiGraphics gg, int x, int y, int width, int height) {
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 112, 0, 48, 48, 6, x, y, width, height);
    }

    public static void drawWoodFrame(GuiGraphics gg, int x, int y, int width, int height) {
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 168, 0, 48, 48, 6, x, y, width, height);
    }

    public static void drawButtonPlate(GuiGraphics gg, int x, int y, int width, int height,
                                       boolean selected, boolean active, boolean hoveredOrFocused) {
        int v = !active ? 168 : (selected ? 140 : (hoveredOrFocused ? 112 : 84));
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 0, v, 96, 24, 5, x, y, width, height);
    }

    public static void drawTileCell(GuiGraphics gg, int x, int y, int width, int height, boolean hovered) {
        int u = hovered ? 132 : 104;
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, u, 84, 24, 24, 4, x, y, width, height);
    }

    public static void drawCheckboxBox(GuiGraphics gg, int x, int y, boolean checked) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int u = checked ? 124 : 104;
        gg.blit(UI_SHEET, x, y, 16, 16, (float) u, 112.0F, 16, 16, UI_SIZE, UI_SIZE);
    }

    public static void drawDivider(GuiGraphics gg, int x, int y, int width) {
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 104, 168, 24, 3, 4, x, y, width, 3);
    }

    public static void drawScrollbar(GuiGraphics gg, int x, int y, int trackH, int offset, int visibleCount, int totalCount) {
        if (totalCount <= visibleCount || trackH < 16) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 104, 136, 12, 24, 4, x, y, 12, trackH);
        int maxOff = Math.max(1, totalCount - visibleCount);
        int thumbH = Math.max(14, Math.round((float) visibleCount / (float) totalCount * trackH));
        int travel = Math.max(0, trackH - thumbH);
        int thumbY = y + Math.round((float) offset / (float) maxOff * travel);
        ActivitiesNineSlice.draw(gg, UI_SHEET, UI_SIZE, UI_SIZE, 120, 136, 10, 24, 4, x + 1, thumbY, 10, thumbH);
    }

    public static void drawTitleBanner(GuiGraphics gg, Font font, int centerX, int bannerY,
                                       int maxBannerWidth, Component title, @Nullable Icon leadingIcon) {
        int iconRoom = leadingIcon != null ? 16 : 0;
        int bannerW = Math.min(maxBannerWidth, Math.max(124, Math.min(250, font.width(title) + 60 + iconRoom)));
        int x = centerX - bannerW / 2;
        int side = Math.min(20, bannerW / 3);
        int midW = Math.max(4, bannerW - 2 * side);

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        gg.blit(UI_SHEET, x, bannerY, side, 24, 0.0F, 56.0F, 20, 24, UI_SIZE, UI_SIZE);
        gg.blit(UI_SHEET, x + side, bannerY, midW, 24, 20.0F, 56.0F, 88, 24, UI_SIZE, UI_SIZE);
        gg.blit(UI_SHEET, x + side + midW, bannerY, side, 24, 108.0F, 56.0F, 20, 24, UI_SIZE, UI_SIZE);

        int maxTextW = Math.max(24, bannerW - 44 - iconRoom);
        int rawW = font.width(title);
        float scale = rawW > maxTextW ? Math.max(0.55F, (float) maxTextW / (float) rawW) : 1.0F;
        int drawnW = Math.round(rawW * scale);
        int totalW = (leadingIcon != null ? 15 : 0) + drawnW;
        int sx = centerX - totalW / 2;
        if (leadingIcon != null) {
            drawIcon(gg, leadingIcon, sx, bannerY + 6, 12);
            sx += 15;
        }
        drawScaled(gg, font, title, sx, bannerY + 8, scale, ActivitiesPalette.TITLE_GOLD, true);
    }

    public static void drawIcon(GuiGraphics gg, Icon icon, int x, int y, int size) {
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        gg.blit(ICONS_ATLAS, x, y, size, size,
                (float) (icon.col * ICON_CELL), (float) (icon.row * ICON_CELL),
                ICON_CELL, ICON_CELL, ICONS_W, ICONS_H);
    }

    public static void drawFitted(GuiGraphics gg, Font font, Component text,
                                  int x, int y, int maxW, int color, boolean shadow) {
        int w = font.width(text);
        if (w <= maxW || maxW <= 4) {
            gg.drawString(font, text, x, y, color, shadow);
            return;
        }
        float scale = Math.max(0.55F, (float) maxW / (float) w);
        drawScaled(gg, font, text, x, y, scale, color, shadow);
    }

    public static void drawFittedCentered(GuiGraphics gg, Font font, Component text,
                                          int centerX, int y, int maxW, int color, boolean shadow) {
        int w = font.width(text);
        float scale = (w > maxW && maxW > 4) ? Math.max(0.55F, (float) maxW / (float) w) : 1.0F;
        int drawnW = Math.round(w * scale);
        drawScaled(gg, font, text, centerX - drawnW / 2, y, scale, color, shadow);
    }

    private static void drawScaled(GuiGraphics gg, Font font, Component text,
                                   int x, int y, float scale, int color, boolean shadow) {
        if (scale >= 0.999F) {
            gg.drawString(font, text, x, y, color, shadow);
            return;
        }
        gg.pose().pushPose();
        gg.pose().translate((float) x, (float) y, 0.0F);
        gg.pose().scale(scale, scale, 1.0F);
        gg.drawString(font, text, 0, 0, color, shadow);
        gg.pose().popPose();
    }
}
