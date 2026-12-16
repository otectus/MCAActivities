package dev.otectus.mcaactivities.client;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.hud.ActivityHudOverlay;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;

/**
 * FORGE-bus client tick and overlay listeners.
 */
@Mod.EventBusSubscriber(modid = McaActivitiesMod.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientForgeEvents {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private ClientForgeEvents() {}

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) {
            return;
        }
        while (Keybinds.OPEN_JOURNAL.consumeClick()) {
            ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                    C2SActivityControlPacket.Action.REQUEST_JOURNAL, ZERO_UUID));
        }
        while (Keybinds.QUICK_INVITE.consumeClick()) {
            if (mc.hitResult instanceof EntityHitResult ehr) {
                ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                        C2SActivityControlPacket.Action.OPEN_SELECTION_FOR_NPC, ehr.getEntity().getUUID()));
            } else {
                ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                        C2SActivityControlPacket.Action.JOIN_NEAREST, ZERO_UUID));
            }
        }
    }

    @SubscribeEvent
    public static void onRenderGuiOverlay(RenderGuiOverlayEvent.Post event) {
        if (event.getOverlay().id().equals(VanillaGuiOverlay.HOTBAR.id())) {
            ActivityHudOverlay.render(event.getGuiGraphics());
        }
    }
}
