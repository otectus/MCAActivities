package dev.otectus.mcaactivities.client;

import dev.otectus.mcaactivities.network.ActivitiesNetwork;
import dev.otectus.mcaactivities.network.packets.C2SActivityControlPacket;
import dev.otectus.mcaactivities.network.packets.C2SInvitationActionPacket;
import dev.otectus.mcaactivities.network.packets.S2COpenJournalPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * Optional client-side cooperative presentation bridge (0.1.3+) for companion UI coordinators
 * such as MCA: Unified. Keeps all tabletop games, physical furniture, and Table Top Craft
 * world-first interactions strictly native.
 */
public final class ActivitiesPresentationHooks {
    private static final UUID ZERO_UUID = new UUID(0L, 0L);

    private static volatile BooleanSupplier suppressActivityHud;
    private static volatile BooleanSupplier journalOpenInterceptor;
    private static volatile long suppressStandaloneJournalUntilMs;

    private ActivitiesPresentationHooks() {}

    public static void setSuppressActivityHud(BooleanSupplier supplier) {
        suppressActivityHud = supplier;
    }

    public static boolean isActivityHudSuppressed() {
        BooleanSupplier s = suppressActivityHud;
        return s != null && s.getAsBoolean();
    }

    public static void setJournalOpenInterceptor(BooleanSupplier interceptor) {
        journalOpenInterceptor = interceptor;
    }

    public static boolean tryInterceptJournalOpen() {
        BooleanSupplier i = journalOpenInterceptor;
        return i != null && i.getAsBoolean();
    }

    static boolean shouldSuppressStandaloneJournalScreen() {
        return System.currentTimeMillis() <= suppressStandaloneJournalUntilMs;
    }

    public static void requestJournal() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null) {
            suppressStandaloneJournalUntilMs = System.currentTimeMillis() + 5000L;
            ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                    C2SActivityControlPacket.Action.REQUEST_JOURNAL, ZERO_UUID));
        }
    }

    public static void sendInvitationAction(UUID invitationId, String actionName) {
        Minecraft mc = Minecraft.getInstance();
        if (invitationId == null || actionName == null || mc.player == null || mc.getConnection() == null) {
            return;
        }
        C2SInvitationActionPacket.Action action;
        try {
            action = C2SInvitationActionPacket.Action.valueOf(actionName.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return;
        }
        String activityId = "";
        S2COpenJournalPacket journal = ClientPacketHandler.lastJournal();
        if (journal != null) {
            for (S2COpenJournalPacket.InvitationDto inv : journal.invitations()) {
                if (invitationId.equals(inv.invitationId())) {
                    activityId = inv.activityId();
                    break;
                }
            }
        }
        long postponeDelay = action == C2SInvitationActionPacket.Action.POSTPONE ? 2400L : 0L;
        ActivitiesNetwork.sendToServer(new C2SInvitationActionPacket(
                action, invitationId, ZERO_UUID, activityId, false, postponeDelay, List.of()));
        requestJournal();
    }

    public static void openSelectionForNpc(UUID npcUuid) {
        Minecraft mc = Minecraft.getInstance();
        if (npcUuid != null && mc.player != null && mc.getConnection() != null) {
            ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                    C2SActivityControlPacket.Action.OPEN_SELECTION_FOR_NPC, npcUuid));
        }
    }

    public static void openBoardChallenge(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        if (pos != null && mc.player != null && mc.getConnection() != null) {
            ActivitiesNetwork.sendToServer(C2SActivityControlPacket.forBoardPos(
                    C2SActivityControlPacket.Action.OPEN_BOARD_CHALLENGE, pos));
        }
    }

    public static void openActiveBoardScreen() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null) {
            UUID activeId = ClientPacketHandler.activeMatchIdForWorldPrompt().orElse(ZERO_UUID);
            ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                    C2SActivityControlPacket.Action.OPEN_ACTIVE_BOARD_SCREEN, activeId));
        }
    }

    public static void leaveCurrentActivity() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.getConnection() != null) {
            ActivitiesNetwork.sendToServer(new C2SActivityControlPacket(
                    C2SActivityControlPacket.Action.LEAVE_CURRENT, ZERO_UUID));
        }
    }
}
