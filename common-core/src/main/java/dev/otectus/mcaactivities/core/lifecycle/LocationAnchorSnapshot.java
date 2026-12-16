package dev.otectus.mcaactivities.core.lifecycle;

import java.util.List;

/**
 * Pure-Java representation of a validated activity location and optional seats.
 */
public record LocationAnchorSnapshot(
        String dimensionId,
        int x,
        int y,
        int z,
        String locationType,
        String blockKind,
        List<BlockCoord> seatCoords,
        String displayName,
        String settlementId
) {
    public LocationAnchorSnapshot {
        seatCoords = seatCoords == null ? List.of() : List.copyOf(seatCoords);
    }

    public record BlockCoord(int x, int y, int z, float yaw) {}
}
