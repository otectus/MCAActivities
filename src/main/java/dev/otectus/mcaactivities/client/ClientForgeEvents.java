package dev.otectus.mcaactivities.client;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.client.hud.ActivityHudOverlay;
import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import java.util.UUID;

/**
 * Game-bus client tick and overlay listeners.
 */
@EventBusSubscriber(modid = McaActivitiesMod.MOD_ID, value = Dist.CLIENT)
public final class ClientForgeEvents {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private ClientForgeEvents() {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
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
    public static void onRenderGuiOverlay(RenderGuiLayerEvent.Post event) {
        if (event.getName().equals(VanillaGuiLayers.HOTBAR)) {
            ActivityHudOverlay.render(event.getGuiGraphics());
        }
    }
}
