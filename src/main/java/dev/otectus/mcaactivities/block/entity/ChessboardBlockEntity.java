package dev.otectus.mcaactivities.block.entity;

import dev.otectus.mcaactivities.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

public class ChessboardBlockEntity extends BlockEntity {
    private UUID activeMatchId;
    private String fenSnapshot = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
    private int lastFrom = -1;
    private int lastTo = -1;

    public ChessboardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CHESSBOARD.get(), pos, state);
    }

    public UUID getActiveMatchId() { return activeMatchId; }

    public void setActiveMatch(UUID matchId, String fen, int from, int to) {
        this.activeMatchId = matchId;
        if (fen != null && !fen.isBlank()) {
            this.fenSnapshot = fen;
        }
        this.lastFrom = from;
        this.lastTo = to;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public void clearMatch() {
        this.activeMatchId = null;
        this.lastFrom = -1;
        this.lastTo = -1;
        setChanged();
        if (level != null && !level.isClientSide) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
        }
    }

    public String getFenSnapshot() { return fenSnapshot; }
    public int getLastFrom() { return lastFrom; }
    public int getLastTo() { return lastTo; }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (activeMatchId != null) {
            tag.putUUID("ActiveMatchId", activeMatchId);
        }
        tag.putString("Fen", fenSnapshot);
        tag.putInt("LastFrom", lastFrom);
        tag.putInt("LastTo", lastTo);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        activeMatchId = tag.hasUUID("ActiveMatchId") ? tag.getUUID("ActiveMatchId") : null;
        fenSnapshot = tag.contains("Fen") ? tag.getString("Fen")
                : "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";
        lastFrom = tag.contains("LastFrom") ? tag.getInt("LastFrom") : -1;
        lastTo = tag.contains("LastTo") ? tag.getInt("LastTo") : -1;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveWithoutMetadata(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
