package dev.otectus.mcaactivities.location;

import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.entity.SeatEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Coordinates safe, dimension-scoped seating for both players and MCA villagers using SeatEntity mounts
 * (producing natural sitting poses via MCA's HumanoidModel.riding without locking entities or leaking spots).
 */
public final class SeatingService {
    public record SeatKey(String dimensionId, BlockPos pos) {
        public SeatKey {
            Objects.requireNonNull(dimensionId, "dimensionId");
            pos = Objects.requireNonNull(pos, "pos").immutable();
        }

        public static SeatKey of(ServerLevel level, BlockPos pos) {
            return new SeatKey(level.dimension().location().toString(), pos);
        }
    }

    private final List<McaActivitiesApi.SeatingProvider> externalProviders = new CopyOnWriteArrayList<>();
    private final Map<UUID, SeatEntity> activeSeatsByRider = new ConcurrentHashMap<>();
    private final Map<SeatKey, UUID> occupiedBlockSpots = new ConcurrentHashMap<>();

    public void registerProvider(McaActivitiesApi.SeatingProvider provider) {
        if (provider != null) externalProviders.add(provider);
    }

    public boolean sitAt(ServerLevel level, LivingEntity rider, BlockPos seatPos, float facingYaw) {
        if (level == null || rider == null || seatPos == null || !rider.isAlive()) return false;
        if (!level.isLoaded(seatPos)) return false;

        standUp(rider);
        SeatKey key = SeatKey.of(level, seatPos);
        UUID occupantId = occupiedBlockSpots.get(key);
        if (occupantId != null) {
            SeatEntity occupantSeat = activeSeatsByRider.get(occupantId);
            if (occupantSeat != null && !occupantSeat.isRemoved() && !occupantSeat.getPassengers().isEmpty()) {
                return false;
            }
            // Evict leaked/stale occupancy automatically (MA-008)
            occupiedBlockSpots.remove(key, occupantId);
            if (occupantSeat == null || occupantSeat.isRemoved() || occupantSeat.getPassengers().isEmpty()) {
                activeSeatsByRider.remove(occupantId, occupantSeat);
            }
        }

        double yOffset = 0.35;
        float yaw = facingYaw;
        boolean externalMatched = false;
        for (McaActivitiesApi.SeatingProvider p : externalProviders) {
            Optional<McaActivitiesApi.SeatingSpot> ext = p.findSeat(level, seatPos);
            if (ext.isPresent()) {
                yOffset = ext.get().seatYOffset();
                yaw = ext.get().facingYaw();
                externalMatched = true;
                break;
            }
        }

        if (!externalMatched) {
            BlockState state = level.getBlockState(seatPos);
            if (state.getBlock() instanceof StairBlock) {
                yOffset = 0.42;
            } else if (state.getBlock() instanceof SlabBlock) {
                yOffset = 0.40;
            } else if (!LocationDiscoveryService.isSeatableBlock(state)) {
                yOffset = 0.05; // Blanket or floor sitting
            }
        }

        UUID riderId = rider.getUUID();
        SeatEntity seat = SeatEntity.create(level, seatPos, yOffset, yaw);
        seat.setOnRemovedCallback(() -> releaseOccupancy(key, riderId, seat));
        if (!level.addFreshEntity(seat)) {
            return false;
        }
        if (!rider.startRiding(seat, true)) {
            seat.discard();
            return false;
        }
        rider.setYRot(yaw);
        rider.setYHeadRot(yaw);
        activeSeatsByRider.put(riderId, seat);
        occupiedBlockSpots.put(key, riderId);
        return true;
    }

    private void releaseOccupancy(SeatKey key, UUID riderId, SeatEntity seat) {
        occupiedBlockSpots.remove(key, riderId);
        activeSeatsByRider.remove(riderId, seat);
    }

    public boolean isOccupied(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return false;
        SeatKey key = SeatKey.of(level, pos);
        UUID occupantId = occupiedBlockSpots.get(key);
        if (occupantId == null) return false;
        SeatEntity seat = activeSeatsByRider.get(occupantId);
        if (seat == null || seat.isRemoved() || seat.getPassengers().isEmpty()) {
            occupiedBlockSpots.remove(key, occupantId);
            activeSeatsByRider.remove(occupantId, seat);
            return false;
        }
        return true;
    }

    public void standUp(LivingEntity rider) {
        if (rider == null) return;
        UUID riderId = rider.getUUID();
        SeatEntity seat = activeSeatsByRider.remove(riderId);
        if (rider.getVehicle() instanceof SeatEntity currentSeat) {
            rider.stopRiding();
            if (rider instanceof Mob) {
                // Until it next moves a dismounted mob counts as airborne, which cannot find a path: its brain would
                // drop the walk target it was just given, and MCA's Go Home sets that only once.
                rider.setOnGround(true);
            }
            currentSeat.discard();
        }
        if (seat != null && !seat.isRemoved()) {
            seat.discard();
        }
        occupiedBlockSpots.values().removeIf(id -> id.equals(riderId));
    }

    public void cleanupAll(MinecraftServer server) {
        for (SeatEntity seat : activeSeatsByRider.values()) {
            if (seat != null && !seat.isRemoved()) {
                seat.ejectPassengers();
                seat.discard();
            }
        }
        activeSeatsByRider.clear();
        occupiedBlockSpots.clear();
        if (server != null) {
            for (ServerLevel level : server.getAllLevels()) {
                List<SeatEntity> stale = new java.util.ArrayList<>();
                for (var entity : level.getAllEntities()) {
                    if (entity instanceof SeatEntity seat) {
                        stale.add(seat);
                    }
                }
                for (SeatEntity seat : stale) {
                    seat.ejectPassengers();
                    seat.discard();
                }
            }
        }
    }
}
