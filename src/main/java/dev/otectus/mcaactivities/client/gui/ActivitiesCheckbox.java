package dev.otectus.mcaactivities.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/** Stoneborn-styled checkbox control for invitation guest toggles (replaces vanilla Checkbox). */
public final class ActivitiesCheckbox extends Button {

    private boolean checked;
    private final Consumer<Boolean> onToggle;

    public ActivitiesCheckbox(int x, int y, int width, int height,
                              Component label, boolean initialChecked, Consumer<Boolean> onToggle) {
        super(x, y, width, height, label, b -> {}, DEFAULT_NARRATION);
        this.checked = initialChecked;
        this.onToggle = onToggle;
    }

    @Override
    public void onPress() {
        this.checked = !this.checked;
        this.onToggle.accept(this.checked);
    }

    public boolean checked() {
        return checked;
    }

    @Override
    protected void renderWidget(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
        Font font = Minecraft.getInstance().font;
        gg.setColor(1.0F, 1.0F, 1.0F, this.alpha);
        try {
            if (isHoveredOrFocused()) {
                gg.fill(getX(), getY(), getX() + getWidth(), getY() + getHeight(), 0x33A97A39);
            }
            int boxY = getY() + (getHeight() - 16) / 2;
            ActivitiesTextures.drawCheckboxBox(gg, getX() + 1, boxY, this.checked);
            int textCol = isHoveredOrFocused() ? ActivitiesPalette.GOLD_HIGHLIGHT : ActivitiesPalette.TEXT_PRIMARY;
            ActivitiesTextures.drawFitted(gg, font, getMessage(),
                    getX() + 21, getY() + (getHeight() - 8) / 2,
                    Math.max(12, getWidth() - 24), textCol, true);
        } finally {
            gg.setColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }
}
