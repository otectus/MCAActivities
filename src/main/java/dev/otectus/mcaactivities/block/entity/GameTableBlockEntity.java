package dev.otectus.mcaactivities.block.entity;

import dev.otectus.mcaactivities.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

public class GameTableBlockEntity extends BlockEntity {
    private UUID activeMatchId;
    private String preferredGameId = "mcaactivities:tavern_dice";

    public GameTableBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.GAME_TABLE.get(), pos, state);
    }

    public UUID getActiveMatchId() { return activeMatchId; }
    public void setActiveMatchId(UUID activeMatchId) {
        this.activeMatchId = activeMatchId;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public String getPreferredGameId() { return preferredGameId; }
    public void setPreferredGameId(String preferredGameId) {
        this.preferredGameId = preferredGameId == null ? "mcaactivities:tavern_dice" : preferredGameId;
        setChanged();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (activeMatchId != null) tag.putUUID("ActiveMatchId", activeMatchId);
        tag.putString("PreferredGame", preferredGameId);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        activeMatchId = tag.hasUUID("ActiveMatchId") ? tag.getUUID("ActiveMatchId") : null;
        if (tag.contains("PreferredGame")) preferredGameId = tag.getString("PreferredGame");
    }

    @Override
    public CompoundTag getUpdateTag() {
        return saveWithoutMetadata();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
