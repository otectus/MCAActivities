package dev.otectus.mcaactivities.client.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.otectus.mcaactivities.client.ClientPacketHandler;
import dev.otectus.mcaactivities.client.Keybinds;
import dev.otectus.mcaactivities.client.gui.ActivitiesPalette;
import dev.otectus.mcaactivities.client.gui.ActivitiesTextures;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.network.packets.S2CActivityHudSyncPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Restrained Stoneborn top-right activity status indicator (§23.3).
 */
public final class ActivityHudOverlay {
    private ActivityHudOverlay() {}

    public static void render(GuiGraphics gg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.screen != null) {
            return;
        }
        if (!ActivitiesConfig.CLIENT.showActivityHud.get()
                || dev.otectus.mcaactivities.client.ActivitiesPresentationHooks.isActivityHudSuppressed()) {
            return;
        }
        S2CActivityHudSyncPacket sync = ClientPacketHandler.lastHudSync();
        if (sync == null || !sync.active()) {
            return;
        }

        Font font = mc.font;
        Component title = sync.titleKey().isBlank()
                ? Component.literal(sync.activityId())
                : Component.translatable(sync.titleKey());
        String subText = sync.locationName().isBlank()
                ? Component.translatable("gui.mcaactivities.hud.participants", sync.participantCount()).getString()
                : sync.locationName() + " • " + Component.translatable("gui.mcaactivities.hud.participants", sync.participantCount()).getString();

        boolean hasPrompt = !sync.promptText().isBlank() && !sync.quietActivity();
        String resolvedPrompt = hasPrompt ? resolvePromptKeyTokens(sync.promptText()) : "";
        int textW = Math.max(font.width(title), font.width(subText));
        if (hasPrompt) {
            textW = Math.max(textW, font.width(resolvedPrompt));
        }
        int boxW = Math.max(138, Math.min(232, textW + 30));
        int boxH = hasPrompt ? 46 : 34;
        int x0 = gg.guiWidth() - boxW - 8;
        int y0 = 8;

        ActivitiesTextures.drawDarkWell(gg, x0, y0, boxW, boxH);
        gg.fill(x0 + 2, y0 + 2, x0 + boxW - 2, y0 + 3, ActivitiesPalette.AMBER_ACCENT);
        ActivitiesTextures.drawIcon(gg, iconForActivity(sync.activityId()), x0 + 6, y0 + 7, 12);
        RenderSystem.disableBlend();

        int maxTextW = Math.max(40, boxW - 28);
        ActivitiesTextures.drawFitted(gg, font, title, x0 + 22, y0 + 7, maxTextW, ActivitiesPalette.TITLE_GOLD, true);
        ActivitiesTextures.drawFitted(gg, font, Component.literal(subText),
                x0 + 22, y0 + 19, maxTextW, ActivitiesPalette.TEXT_SECONDARY, true);

        if (hasPrompt) {
            ActivitiesTextures.drawFitted(gg, font, Component.literal(resolvedPrompt),
                    x0 + 22, y0 + 31, maxTextW, ActivitiesPalette.AMBER_ACCENT, true);
        }
    }

    private static String resolvePromptKeyTokens(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String quickKey = Keybinds.QUICK_INVITE.getTranslatedKeyMessage().getString();
        String boardKey = Keybinds.OPEN_BOARD_VIEW.getTranslatedKeyMessage().getString();
        return raw.replace("{QUICK_KEY}", quickKey).replace("{BOARD_KEY}", boardKey);
    }

    private static ActivitiesTextures.Icon iconForActivity(String activityId) {
        String id = activityId == null ? "" : activityId.toLowerCase(Locale.ROOT);
        if (id.contains("chess")) return ActivitiesTextures.Icon.CHESS;
        if (id.contains("dice")) return ActivitiesTextures.Icon.DICE;
        if (id.contains("connect") || id.contains("four")) return ActivitiesTextures.Icon.CONNECT_FOUR;
        if (id.contains("tic")) return ActivitiesTextures.Icon.TIC_TAC_TOE;
        return ActivitiesTextures.Icon.JOURNAL;
    }
}
