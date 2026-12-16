package dev.otectus.mcaactivities.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/** Nine-slice helper for MCAActivities Stoneborn sheets. */
public final class ActivitiesNineSlice {

    private ActivitiesNineSlice() {}

    public static void draw(GuiGraphics gg, ResourceLocation tex,
                            int texW, int texH, int u, int v, int uW, int vH, int corner,
                            int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        int cx = Math.min(corner, Math.min(width / 2, (uW - 1) / 2));
        int cy = Math.min(corner, Math.min(height / 2, (vH - 1) / 2));
        int[] xs = {0, cx, width - cx, width};
        int[] ys = {0, cy, height - cy, height};
        int[] us = {0, cx, uW - cx, uW};
        int[] vs = {0, cy, vH - cy, vH};
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 3; col++) {
                int w = xs[col + 1] - xs[col];
                int h = ys[row + 1] - ys[row];
                if (w > 0 && h > 0) {
                    gg.blit(tex, x + xs[col], y + ys[row], w, h, (float) (u + us[col]), (float) (v + vs[row]),
                            us[col + 1] - us[col], vs[row + 1] - vs[row], texW, texH);
                }
            }
        }
    }
}
