package dev.otectus.mcaactivities.block.entity;

import dev.otectus.mcaactivities.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Optional location definition anchor allowing builders to tag spaces (e.g., tavern, park, garden).
 */
public class ActivityMarkerBlockEntity extends BlockEntity {
    public static final List<String> PRESET_TYPES = List.of(
            "tavern", "village_square", "garden", "park", "scenic_overlook", "dining_area", "library", "gathering_hall"
    );

    private String locationType = "tavern";
    private String label = "Gathering Spot";
    private int radius = 8;

    public ActivityMarkerBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.ACTIVITY_MARKER.get(), pos, state);
    }

    public String getLocationType() { return locationType; }
    public String getLabel() { return label; }
    public int getRadius() { return radius; }

    public void setMarker(String type, String label, int radius) {
        if (type != null && !type.isBlank()) this.locationType = type;
        if (label != null && !label.isBlank()) this.label = label;
        this.radius = Math.max(2, Math.min(24, radius));
        setChanged();
    }

    public String cycleType() {
        int idx = PRESET_TYPES.indexOf(locationType);
        locationType = PRESET_TYPES.get((idx + 1) % PRESET_TYPES.size());
        setChanged();
        return locationType;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.putString("LocationType", locationType);
        tag.putString("Label", label);
        tag.putInt("Radius", radius);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        if (tag.contains("LocationType")) locationType = tag.getString("LocationType");
        if (tag.contains("Label")) label = tag.getString("Label");
        if (tag.contains("Radius")) radius = Math.max(2, Math.min(24, tag.getInt("Radius")));
    }
}
