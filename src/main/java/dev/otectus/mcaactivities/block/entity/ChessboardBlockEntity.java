package dev.otectus.mcaactivities.block.entity;

import dev.otectus.mcaactivities.core.game.chess.ChessPosition;
import dev.otectus.mcaactivities.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.UUID;

public class ChessboardBlockEntity extends BlockEntity {
    private UUID activeMatchId;
    private String fenSnapshot = ChessPosition.START_FEN;
    private int lastFrom = -1;
    private int lastTo = -1;
    private transient String cachedFen;
    private transient ChessPosition cachedPosition;

    public ChessboardBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CHESSBOARD.get(), pos, state);
    }

    public UUID getActiveMatchId() { return activeMatchId; }

    public void setActiveMatch(UUID matchId, String fen, int from, int to) {
        this.activeMatchId = matchId;
        if (fen != null && !fen.isBlank() && !fen.equals(this.fenSnapshot)) {
            this.fenSnapshot = fen;
            this.cachedFen = null;
            this.cachedPosition = null;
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

    /**
     * Returns the parsed {@link ChessPosition} cached against {@link #fenSnapshot} so
     * {@code ChessboardBlockEntityRenderer} performs zero FEN parses per steady render frame (MA-017).
     */
    public ChessPosition getCachedPosition() {
        String fen = this.fenSnapshot;
        if (fen == null || fen.isBlank()) {
            return null;
        }
        if (fen.equals(this.cachedFen) && this.cachedPosition != null) {
            return this.cachedPosition;
        }
        try {
            ChessPosition parsed = ChessPosition.fromFen(fen);
            this.cachedFen = fen;
            this.cachedPosition = parsed;
            return parsed;
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        if (activeMatchId != null) {
            tag.putUUID("ActiveMatchId", activeMatchId);
        }
        tag.putString("Fen", fenSnapshot);
        tag.putInt("LastFrom", lastFrom);
        tag.putInt("LastTo", lastTo);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        activeMatchId = tag.hasUUID("ActiveMatchId") ? tag.getUUID("ActiveMatchId") : null;
        String loadedFen = tag.contains("Fen") ? tag.getString("Fen") : ChessPosition.START_FEN;
        if (!loadedFen.equals(this.fenSnapshot)) {
            this.fenSnapshot = loadedFen;
            this.cachedFen = null;
            this.cachedPosition = null;
        }
        lastFrom = tag.contains("LastFrom") ? tag.getInt("LastFrom") : -1;
        lastTo = tag.contains("LastTo") ? tag.getInt("LastTo") : -1;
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
