package dev.otectus.mcaactivities.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import javax.annotation.Nullable;

/** Stoneborn textured button supporting tabs, optional 32x32 icons, carved board tiles, and auto-fitted text. */
public class ActivitiesButton extends Button {

    @Nullable
    private final ActivitiesTextures.Icon icon;
    private final boolean selected;
    private final boolean iconOnly;
    private final int iconSize;

    protected ActivitiesButton(int x, int y, int width, int height, Component message,
                               @Nullable ActivitiesTextures.Icon icon, boolean selected,
                               boolean iconOnly, int iconSize, @Nullable Tooltip tooltip, OnPress onPress) {
        super(x, y, width, height, message, onPress, DEFAULT_NARRATION);
        this.icon = icon;
        this.selected = selected;
        this.iconOnly = iconOnly;
        this.iconSize = iconSize;
        if (tooltip != null) {
            setTooltip(tooltip);
        }
    }

    public static ActivitiesButton plain(int x, int y, int width, int height, Component message, OnPress onPress) {
        return new ActivitiesButton(x, y, width, height, message, null, false, false, 10, null, onPress);
    }

    public static ActivitiesButton tab(int x, int y, int width, int height, Component message,
                                         @Nullable ActivitiesTextures.Icon icon, boolean selected, OnPress onPress) {
        return new ActivitiesButton(x, y, width, height, message, icon, selected, false, 10, null, onPress);
    }

    public static ActivitiesButton withIcon(int x, int y, int width, int height, Component message,
                                            ActivitiesTextures.Icon icon, OnPress onPress) {
        return new ActivitiesButton(x, y, width, height, message, icon, false, false, 10, null, onPress);
    }

    public static ActivitiesButton iconOnly(int x, int y, int width, int height, Component narration,
                                            ActivitiesTextures.Icon icon, int iconSize, OnPress onPress) {
        return new ActivitiesButton(x, y, width, height, narration, icon, false, true,
                iconSize, Tooltip.create(narration), onPress);
    }

    @Override
    protected void renderWidget(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        gg.setColor(1.0F, 1.0F, 1.0F, this.alpha);
        try {
            ActivitiesTextures.drawButtonPlate(gg, getX(), getY(), getWidth(), getHeight(),
                    this.selected, this.active, isHoveredOrFocused());
            if (iconOnly && icon != null) {
                float a = this.active ? this.alpha : this.alpha * 0.45F;
                gg.setColor(1.0F, 1.0F, 1.0F, a);
                ActivitiesTextures.drawIcon(gg, icon,
                        getX() + (getWidth() - iconSize) / 2,
                        getY() + (getHeight() - iconSize) / 2,
                        iconSize);
                return;
            }
            renderLabel(gg, font);
        } finally {
            gg.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    private void renderLabel(GuiGraphics gg, Font font) {
        Component label = getMessage();
        int textColor = this.selected
                ? ActivitiesPalette.TITLE_GOLD
                : (!this.active ? ActivitiesPalette.TEXT_DISABLED
                : (isHoveredOrFocused() ? ActivitiesPalette.GOLD_HIGHLIGHT : ActivitiesPalette.TEXT_PRIMARY));

        int rawW = font.width(label);
        boolean showIcon = icon != null && getWidth() >= rawW + iconSize + 10;
        int gap = showIcon ? 3 : 0;
        int availW = Math.max(8, getWidth() - 8 - (showIcon ? iconSize + gap : 0));
        float scale = rawW > availW ? Math.max(0.55F, (float) availW / (float) rawW) : 1.0F;
        int drawnW = Math.round(rawW * scale);
        int totalW = (showIcon ? iconSize + gap : 0) + drawnW;
        int startX = getX() + Math.max(4, (getWidth() - totalW) / 2);

        if (showIcon) {
            ActivitiesTextures.drawIcon(gg, icon, startX, getY() + (getHeight() - iconSize) / 2, iconSize);
            startX += iconSize + gap;
        }
        int textY = getY() + (getHeight() - Math.round(8 * scale)) / 2;
        if (scale < 0.999F) {
            gg.pose().pushPose();
            gg.pose().translate((float) startX, (float) textY, 0.0F);
            gg.pose().scale(scale, scale, 1.0F);
            gg.drawString(font, label, 0, 0, textColor, true);
            gg.pose().popPose();
        } else {
            gg.drawString(font, label, startX, textY, textColor, true);
        }
    }
}
