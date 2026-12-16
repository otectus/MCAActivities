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
        int c = Math.min(corner, Math.min(width / 2, height / 2));
        gg.blitNineSliced(tex, x, y, width, height, c, c, c, c, uW, vH, u, v);
    }
}
