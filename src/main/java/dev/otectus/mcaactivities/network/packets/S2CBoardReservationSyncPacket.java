package dev.otectus.mcaactivities.network.packets;

import dev.otectus.mcaactivities.client.ClientPacketHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Compact dimension-scoped sync of currently reserved tabletop boards and paired chess clocks
 * so the client suppresses TTC native interaction packets/prediction ONLY on reserved positions,
 * while distinguishing participants from spectators cleanly (MA-011).
 */
public record S2CBoardReservationSyncPacket(
        String dimensionId,
        List<SpotDto> spots
) {
    public record SpotDto(BlockPos pos, boolean isClock, String gameId, UUID matchId, String kind, boolean isParticipant) {}

    public static void encode(S2CBoardReservationSyncPacket p, FriendlyByteBuf buf) {
        buf.writeUtf(p.dimensionId == null ? "" : p.dimensionId, 64);
        int count = Math.min(128, p.spots.size());
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            SpotDto s = p.spots.get(i);
            buf.writeBlockPos(s.pos());
            buf.writeBoolean(s.isClock());
            buf.writeUtf(s.gameId(), 64);
            buf.writeUUID(s.matchId());
            buf.writeUtf(s.kind(), 24);
            buf.writeBoolean(s.isParticipant());
        }
    }

    public static S2CBoardReservationSyncPacket decode(FriendlyByteBuf buf) {
        String dim = buf.readUtf(64);
        int count = Math.min(128, Math.max(0, buf.readVarInt()));
        List<SpotDto> spots = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            spots.add(new SpotDto(
                    buf.readBlockPos(), buf.readBoolean(), buf.readUtf(64),
                    buf.readUUID(), buf.readUtf(24), buf.readBoolean()));
        }
        return new S2CBoardReservationSyncPacket(dim, List.copyOf(spots));
    }

    public static void handle(S2CBoardReservationSyncPacket pkt, Supplier<NetworkEvent.Context> ctxSup) {
        NetworkEvent.Context ctx = ctxSup.get();
        ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> ClientPacketHandler.handleReservationSync(pkt)));
        ctx.setPacketHandled(true);
    }
}
