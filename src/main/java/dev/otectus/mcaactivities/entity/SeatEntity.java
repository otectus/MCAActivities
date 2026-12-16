package dev.otectus.mcaactivities.entity;

import dev.otectus.mcaactivities.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;

/**
 * Lightweight invisible mount used so players and MCA villagers adopt genuine sitting poses.
 * Auto-discards immediately on dismount, block removal, or missing support.
 */
public class SeatEntity extends Entity {
    private BlockPos anchorPos = BlockPos.ZERO;
    private double seatOffset = 0.25;
    private int emptyTicks = 0;

    public SeatEntity(EntityType<? extends SeatEntity> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setInvulnerable(true);
    }

    public static SeatEntity create(Level level, BlockPos pos, double yOffset, float yaw) {
        SeatEntity seat = new SeatEntity(ModEntities.SEAT.get(), level);
        seat.anchorPos = pos;
        seat.seatOffset = yOffset;
        seat.setPos(pos.getX() + 0.5, pos.getY() + yOffset, pos.getZ() + 0.5);
        seat.setYRot(yaw);
        return seat;
    }

    @Override
    protected void defineSynchedData() {}

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        if (tag.contains("AnchorX")) {
            anchorPos = new BlockPos(tag.getInt("AnchorX"), tag.getInt("AnchorY"), tag.getInt("AnchorZ"));
        }
        seatOffset = tag.contains("SeatOffset") ? tag.getDouble("SeatOffset") : 0.25;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putInt("AnchorX", anchorPos.getX());
        tag.putInt("AnchorY", anchorPos.getY());
        tag.putInt("AnchorZ", anchorPos.getZ());
        tag.putDouble("SeatOffset", seatOffset);
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) {
            if (getPassengers().isEmpty()) {
                emptyTicks++;
                if (emptyTicks > 2) {
                    discard();
                    return;
                }
            } else {
                emptyTicks = 0;
                if (!level().isLoaded(anchorPos) || lostSupport()) {
                    ejectPassengers();
                    discard();
                }
            }
        }
    }

    /** Sitting on open ground anchors the seat in the air above it, so air alone does not mean the seat is gone. */
    private boolean lostSupport() {
        return level().getBlockState(anchorPos).isAir() && level().getBlockState(anchorPos.below()).isAir();
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        if (!level().isClientSide && getPassengers().isEmpty()) {
            discard();
        }
    }

    @Override
    public double getPassengersRidingOffset() {
        return 0.0;
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        return new Vec3(anchorPos.getX() + 0.5, anchorPos.getY() + 0.5, anchorPos.getZ() + 0.5);
    }

    @Override
    public boolean canBeCollidedWith() {
        return false;
    }

    @Override
    public Packet<ClientGamePacketListener> getAddEntityPacket() {
        return NetworkHooks.getEntitySpawningPacket(this);
    }
}
