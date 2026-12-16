package dev.otectus.mcaactivities.location;

import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Chunk-safe, cached, bounded-budget location discovery and validation service.
 * Never force-loads chunks and always prefers Table Top Craft boards, markers, and known village spaces
 * before falling back to lightweight vanilla heuristics.
 */
public final class LocationDiscoveryService {
    private record CacheKey(String dim, int regionX, int regionZ, String typesKey) {}
    private record CachedResult(long expiresTick, List<LocationAnchorSnapshot> locations) {}

    private final List<McaActivitiesApi.LocationProvider> externalProviders = new CopyOnWriteArrayList<>();
    private final List<TabletopBoardBridge> boardBridges = new CopyOnWriteArrayList<>();
    private final Map<CacheKey, CachedResult> cache = new HashMap<>();
    private final Set<BlockPos> occupiedAnchors = new HashSet<>();
    private final PerformanceMetricsCollector metrics;

    public LocationDiscoveryService(PerformanceMetricsCollector metrics) {
        this.metrics = metrics;
    }

    public void registerLocationProvider(McaActivitiesApi.LocationProvider provider) {
        if (provider != null) externalProviders.add(provider);
    }

    public void registerBoardBridge(TabletopBoardBridge bridge) {
        if (bridge != null) {
            boardBridges.add(bridge);
            boardBridges.sort(Comparator.comparingInt(TabletopBoardBridge::priority).reversed());
        }
    }

    public List<TabletopBoardBridge> boardBridges() {
        return List.copyOf(boardBridges);
    }

    public void markOccupied(BlockPos pos) {
        if (pos != null) occupiedAnchors.add(pos.immutable());
    }

    public void releaseOccupied(BlockPos pos) {
        if (pos != null) occupiedAnchors.remove(pos);
    }

    public void clearOccupied() {
        occupiedAnchors.clear();
        cache.clear();
    }

    public void invalidateCache() {
        cache.clear();
    }

    public Optional<LocationAnchorSnapshot> findBestLocation(ServerLevel level, BlockPos origin,
                                                             List<String> preferredTypes,
                                                             int minSeatsNeeded) {
        List<LocationAnchorSnapshot> candidates = discoverLocations(level, origin, preferredTypes,
                ActivitiesConfig.COMMON.activitySearchRadius.get());
        for (LocationAnchorSnapshot loc : candidates) {
            BlockPos anchor = new BlockPos(loc.x(), loc.y(), loc.z());
            if (!level.isLoaded(anchor) || occupiedAnchors.contains(anchor)) continue;
            if (!isSafeSpot(level, anchor)) continue;
            if (minSeatsNeeded > 0 && loc.seatCoords().size() < minSeatsNeeded && !isOpenStandingAllowed(loc.locationType())) {
                continue;
            }
            return Optional.of(loc);
        }
        return Optional.empty();
    }

    public List<LocationAnchorSnapshot> discoverLocations(ServerLevel level, BlockPos origin,
                                                          List<String> desiredTypes, int radius) {
        if (level == null || origin == null || !level.isLoaded(origin)) {
            return List.of();
        }
        long now = level.getGameTime();
        String dim = level.dimension().location().toString();
        String typesKey = String.join(",", desiredTypes);
        CacheKey key = new CacheKey(dim, origin.getX() >> 4, origin.getZ() >> 4, typesKey);
        CachedResult cached = cache.get(key);
        if (cached != null && cached.expiresTick() > now) {
            metrics.recordLocationCache(true);
            return cached.locations();
        }
        metrics.recordLocationCache(false);

        Set<String> desiredSet = Set.copyOf(desiredTypes);
        List<ScoredLocation> scored = new ArrayList<>();
        int r = Math.min(ActivitiesConfig.COMMON.activitySearchRadius.get(), Math.max(8, radius));
        String settlementId = McaCompat.findNearestVillage(level, origin, r)
                .map(v -> "mca:" + v.id())
                .orElse("");

        // 1. External API providers & Table Top Craft bridges (highest priority for matching board types)
        for (McaActivitiesApi.LocationProvider provider : externalProviders) {
            try {
                for (McaActivitiesApi.ActivityLocationMatch m : provider.findLocations(level, origin, r, desiredSet)) {
                    if (level.isLoaded(m.anchorPos())) {
                        List<LocationAnchorSnapshot.BlockCoord> seats = findNearbySeats(level, m.anchorPos(), 3);
                        scored.add(new ScoredLocation(m.priority(), new LocationAnchorSnapshot(
                                dim, m.anchorPos().getX(), m.anchorPos().getY(), m.anchorPos().getZ(),
                                m.locationType().getPath(), m.sourceModId(), seats, m.displayName(), settlementId)));
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        // 2. Saved ActivityMarker anchors
        ActivitiesSavedData saved = ActivitiesSavedData.get(level.getServer());
        for (ActivitiesSavedData.PersistedMarker pm : saved.markers().values()) {
            if (!pm.dimensionId().equals(dim)) continue;
            BlockPos mp = new BlockPos(pm.x(), pm.y(), pm.z());
            if (!level.isLoaded(mp) || mp.distSqr(origin) > (double) r * r) continue;
            if (desiredSet.isEmpty() || desiredSet.contains(pm.locationType())) {
                List<LocationAnchorSnapshot.BlockCoord> seats = findNearbySeats(level, mp, 4);
                scored.add(new ScoredLocation(70, new LocationAnchorSnapshot(
                        dim, mp.getX(), mp.getY(), mp.getZ(),
                        pm.locationType(), "mcaactivities:activity_marker", seats, pm.label(), settlementId)));
            }
        }

        // 3. MCA Village buildings (inn -> tavern/dining, library, town_center -> village_square, house -> home)
        McaCompat.findNearestVillage(level, origin, r).ifPresent(v -> {
            for (McaCompat.McaBuildingView b : v.buildings()) {
                if (!level.isLoaded(b.center())) continue;
                String mapped = mapMcaBuildingType(b.type());
                if (desiredSet.isEmpty() || desiredSet.contains(mapped) || desiredSet.contains(b.type())) {
                    List<LocationAnchorSnapshot.BlockCoord> seats = findNearbySeats(level, b.center(), 6);
                    scored.add(new ScoredLocation(65, new LocationAnchorSnapshot(
                            dim, b.center().getX(), b.center().getY(), b.center().getZ(),
                            mapped, "mca:" + b.type(), seats, v.name() + " " + mapped, settlementId)));
                }
            }
        });

        // 4. Bounded local block scan (checks loaded chunks only, strict step/radius cap)
        scanLocalBlocks(level, origin, Math.min(24, r), desiredSet, dim, settlementId, scored);

        // 5. Fallback scenic / open-ground spot near origin for walks, picnics, or quiet time
        if (scored.isEmpty() && (desiredSet.contains("scenic_overlook") || desiredSet.contains("garden")
                || desiredSet.contains("picnic") || desiredSet.contains("walk_path") || desiredSet.isEmpty())) {
            BlockPos safe = findSafeNearbyGround(level, origin, 6);
            if (safe != null) {
                String fallbackType = desiredSet.isEmpty() ? "village_square" : desiredTypes.get(0);
                scored.add(new ScoredLocation(15, new LocationAnchorSnapshot(
                        dim, safe.getX(), safe.getY(), safe.getZ(),
                        fallbackType, "vanilla:ground", List.of(), "Nearby Clearing", settlementId)));
            }
        }

        scored.sort((a, b) -> {
            int cmp = Integer.compare(b.priority, a.priority);
            if (cmp != 0) return cmp;
            double da = origin.distSqr(new BlockPos(a.loc.x(), a.loc.y(), a.loc.z()));
            double db = origin.distSqr(new BlockPos(b.loc.x(), b.loc.y(), b.loc.z()));
            return Double.compare(da, db);
        });

        List<LocationAnchorSnapshot> out = new ArrayList<>(Math.min(16, scored.size()));
        Set<BlockPos> seen = new HashSet<>();
        for (ScoredLocation s : scored) {
            BlockPos p = new BlockPos(s.loc.x(), s.loc.y(), s.loc.z());
            if (seen.add(p)) {
                out.add(s.loc);
                if (out.size() >= 16) break;
            }
        }

        if (cache.size() > 128) cache.clear();
        cache.put(key, new CachedResult(now + ActivitiesConfig.COMMON.locationCacheTtlTicks.get(), List.copyOf(out)));
        return out;
    }

    private void scanLocalBlocks(ServerLevel level, BlockPos origin, int scanR, Set<String> desired,
                                 String dim, String settlementId, List<ScoredLocation> out) {
        int budget = Math.max(256, ActivitiesConfig.COMMON.locationValidationBudgetPerTick.get() * 48);
        int maxR = Math.min(24, scanR);
        int checked = 0;
        int ox = origin.getX();
        int oy = origin.getY();
        int oz = origin.getZ();
        int[] dyOrder = {0, 1, -1, 2, -2};

        for (int ring = 0; ring <= maxR && checked < budget; ring++) {
            if (ring > 6 && (ring & 1) != 0) continue;
            int step = ring <= 6 ? 1 : 2;
            for (int dy : dyOrder) {
                if (ring > 8 && (dy == 2 || dy == -2)) continue;
                for (int dx = -ring; dx <= ring && checked < budget; dx += step) {
                    for (int dz = -ring; dz <= ring && checked < budget; dz += step) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                        BlockPos pos = new BlockPos(ox + dx, oy + dy, oz + dz);
                        if (!level.isLoaded(pos)) continue;
                        checked++;
                        BlockState st = level.getBlockState(pos);
                        if (st.isAir()) continue;

                        // Table Top Craft / Bridge boards
                        for (TabletopBoardBridge bridge : boardBridges) {
                            Optional<ResourceLocation> g = bridge.detectBoardGame(level, pos);
                            if (g.isPresent() && (desired.isEmpty() || desired.contains("chessboard")
                                    || desired.contains("game_table") || desired.contains(g.get().getPath()))) {
                                List<LocationAnchorSnapshot.BlockCoord> seats = findNearbySeats(level, pos, 3);
                                out.add(new ScoredLocation(95, new LocationAnchorSnapshot(
                                        dim, pos.getX(), pos.getY(), pos.getZ(),
                                        g.get().getPath(), bridge.bridgeId(), seats, "Game Board", settlementId)));
                            }
                        }

                        if (st.is(ModBlocks.CHESSBOARD.get()) && (desired.isEmpty() || desired.contains("chessboard"))) {
                            out.add(new ScoredLocation(85, new LocationAnchorSnapshot(
                                    dim, pos.getX(), pos.getY(), pos.getZ(),
                                    "chessboard", "mcaactivities:chessboard", findNearbySeats(level, pos, 3), "Chessboard", settlementId)));
                        } else if (st.is(ModBlocks.GAME_TABLE.get()) && (desired.isEmpty() || desired.contains("game_table") || desired.contains("tavern"))) {
                            out.add(new ScoredLocation(82, new LocationAnchorSnapshot(
                                    dim, pos.getX(), pos.getY(), pos.getZ(),
                                    "game_table", "mcaactivities:game_table", findNearbySeats(level, pos, 3), "Game Table", settlementId)));
                        } else if (st.is(ModBlocks.PICNIC_BLANKET.get()) && (desired.isEmpty() || desired.contains("picnic") || desired.contains("garden"))) {
                            out.add(new ScoredLocation(80, new LocationAnchorSnapshot(
                                    dim, pos.getX(), pos.getY(), pos.getZ(),
                                    "picnic", "mcaactivities:picnic_blanket",
                                    List.of(new LocationAnchorSnapshot.BlockCoord(pos.getX(), pos.getY(), pos.getZ(), 0f)),
                                    "Picnic Blanket", settlementId)));
                        } else if (st.getBlock() instanceof CampfireBlock && st.getValue(CampfireBlock.LIT)
                                && (desired.isEmpty() || desired.contains("campfire"))) {
                            out.add(new ScoredLocation(75, new LocationAnchorSnapshot(
                                    dim, pos.getX(), pos.getY(), pos.getZ(),
                                    "campfire", "minecraft:campfire", findCampfireRingSpots(level, pos), "Campfire", settlementId)));
                        } else if (desired.contains("fishing") && level.getFluidState(pos).is(Fluids.WATER)) {
                            BlockPos bank = findShoreBankNearWater(level, pos);
                            if (bank != null) {
                                out.add(new ScoredLocation(60, new LocationAnchorSnapshot(
                                        dim, bank.getX(), bank.getY(), bank.getZ(),
                                        "fishing", "vanilla:waterbank",
                                        List.of(new LocationAnchorSnapshot.BlockCoord(bank.getX(), bank.getY(), bank.getZ(), 0f)),
                                        "Water's Edge", settlementId)));
                            }
                        } else if ((desired.contains("garden") || desired.contains("scenic_overlook"))
                                && st.is(BlockTags.FLOWERS)) {
                            out.add(new ScoredLocation(50, new LocationAnchorSnapshot(
                                    dim, pos.getX(), pos.getY(), pos.getZ(),
                                    "garden", "vanilla:garden", findNearbySeats(level, pos, 4), "Garden Patch", settlementId)));
                        } else if ((desired.contains("seating") || desired.contains("quiet"))
                                && isSeatableBlock(st)) {
                            out.add(new ScoredLocation(45, new LocationAnchorSnapshot(
                                    dim, pos.getX(), pos.getY(), pos.getZ(),
                                    "seating", "vanilla:seat",
                                    List.of(new LocationAnchorSnapshot.BlockCoord(pos.getX(), pos.getY(), pos.getZ(), seatYaw(st))),
                                    "Bench / Seat", settlementId)));
                        }
                    }
                }
            }
        }
    }

    public List<LocationAnchorSnapshot.BlockCoord> findNearbySeats(ServerLevel level, BlockPos center, int radius) {
        List<LocationAnchorSnapshot.BlockCoord> seats = new ArrayList<>();
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (!level.isLoaded(p)) continue;
                    BlockState st = level.getBlockState(p);
                    if (isSeatableBlock(st) && hasHeadroom(level, p.above())) {
                        float yaw = yawToward(p, center);
                        seats.add(new LocationAnchorSnapshot.BlockCoord(p.getX(), p.getY(), p.getZ(), yaw));
                        if (seats.size() >= 8) return seats;
                    }
                }
            }
        }
        return seats;
    }

    private List<LocationAnchorSnapshot.BlockCoord> findCampfireRingSpots(ServerLevel level, BlockPos firePos) {
        List<LocationAnchorSnapshot.BlockCoord> ring = new ArrayList<>();
        int[][] offsets = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}, {2, 2}, {-2, -2}, {2, -2}, {-2, 2}};
        for (int[] off : offsets) {
            BlockPos p = firePos.offset(off[0], 0, off[1]);
            if (!level.isLoaded(p)) continue;
            BlockState st = level.getBlockState(p);
            if ((isSeatableBlock(st) || st.isAir()) && hasHeadroom(level, p.above()) && !level.getBlockState(p.below()).isAir()) {
                ring.add(new LocationAnchorSnapshot.BlockCoord(p.getX(), p.getY(), p.getZ(), yawToward(p, firePos)));
            }
        }
        return ring;
    }

    private static BlockPos findShoreBankNearWater(ServerLevel level, BlockPos waterPos) {
        for (Direction d : Direction.Plane.HORIZONTAL) {
            BlockPos side = waterPos.relative(d);
            if (!level.isLoaded(side)) continue;
            BlockState base = level.getBlockState(side);
            if (base.isSolid() && !base.is(Blocks.MAGMA_BLOCK) && hasHeadroom(level, side.above())) {
                return side.above();
            }
        }
        return null;
    }

    private static BlockPos findSafeNearbyGround(ServerLevel level, BlockPos origin, int r) {
        for (int dx = -r; dx <= r; dx += 2) {
            for (int dz = -r; dz <= r; dz += 2) {
                BlockPos p = origin.offset(dx, 0, dz);
                if (level.isLoaded(p) && isSafeSpot(level, p)) return p;
            }
        }
        return level.isLoaded(origin) ? origin : null;
    }

    public static boolean isSafeSpot(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState st = level.getBlockState(pos);
        if (st.is(Blocks.FIRE) || st.is(Blocks.LAVA) || st.is(Blocks.MAGMA_BLOCK) || st.is(Blocks.CACTUS)) {
            return false;
        }
        return hasHeadroom(level, pos.above()) || isSeatableBlock(st);
    }

    private static boolean hasHeadroom(ServerLevel level, BlockPos headPos) {
        if (!level.isLoaded(headPos) || !level.isLoaded(headPos.above())) return false;
        return level.getBlockState(headPos).getCollisionShape(level, headPos).isEmpty()
                && level.getBlockState(headPos.above()).getCollisionShape(level, headPos.above()).isEmpty();
    }

    public static boolean isSeatableBlock(BlockState state) {
        return state.getBlock() instanceof StairBlock
                || state.getBlock() instanceof SlabBlock
                || state.is(ModBlocks.PICNIC_BLANKET.get());
    }

    private static float seatYaw(BlockState state) {
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot();
        }
        return 0f;
    }

    private static float yawToward(BlockPos from, BlockPos target) {
        double dx = target.getX() - from.getX();
        double dz = target.getZ() - from.getZ();
        return (float) (Math.atan2(-dx, dz) * (180.0 / Math.PI));
    }

    private static boolean isOpenStandingAllowed(String type) {
        return "fishing".equals(type) || "walk_path".equals(type) || "scenic_overlook".equals(type)
                || "garden".equals(type) || "village_square".equals(type) || "tavern".equals(type);
    }

    private static String mapMcaBuildingType(String mcaType) {
        if (mcaType == null) return "village_square";
        String t = mcaType.toLowerCase();
        if (t.contains("inn") || t.contains("tavern") || t.contains("bakery")) return "tavern";
        if (t.contains("library") || t.contains("archive")) return "library";
        if (t.contains("fish")) return "fishing";
        if (t.contains("house")) return "home";
        if (t.contains("town_center") || t.contains("square")) return "village_square";
        return t;
    }

    private record ScoredLocation(int priority, LocationAnchorSnapshot loc) {}
}
