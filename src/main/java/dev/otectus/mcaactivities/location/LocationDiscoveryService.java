package dev.otectus.mcaactivities.location;

import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftBoardBridge;
import dev.otectus.mcaactivities.compat.tabletopcraft.TableTopCraftGeometry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.game.TabletopGameId;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.scheduling.PerformanceMetricsCollector;
import dev.otectus.mcaactivities.game.BoardReservationService;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.Fluids;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Chunk-safe, cached, bounded-budget location discovery and validation service.
 *
 * <p>Requires exact game compatibility before scoring a physical board bridge, skips reserved
 * boards, revalidates cached boards live before returning them, and computes opposite-side
 * seat/standing approach points for tabletop boards.
 */
public final class LocationDiscoveryService {
    private static final class BlockTagsHolder {
        static final TagKey<Block> SEATING_TAG =
                TagKey.create(Registries.BLOCK, new ResourceLocation("mcaactivities", "seating"));
        static final TagKey<Block> GAME_TABLES_TAG =
                TagKey.create(Registries.BLOCK, new ResourceLocation("mcaactivities", "game_tables"));
    }

    public static TagKey<Block> seatingTag() { return BlockTagsHolder.SEATING_TAG; }
    public static TagKey<Block> gameTablesTag() { return BlockTagsHolder.GAME_TABLES_TAG; }
    private static final int MAX_CACHE_ENTRIES = 256;

    private record CacheKey(String dim, int regionX, int regionZ, String typesKey) {}
    private record CachedResult(long expiresTick, List<LocationAnchorSnapshot> locations) {}

    public record ClockCandidate(BlockPos pos, TabletopBoardBridge bridge, TabletopBoardBridge.ClockSnapshot snapshot) {}

    private final List<McaActivitiesApi.LocationProvider> externalProviders = new CopyOnWriteArrayList<>();
    private final List<TabletopBoardBridge> boardBridges = new CopyOnWriteArrayList<>();
    private final Map<CacheKey, CachedResult> cache = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<CacheKey, CachedResult> eldest) {
            return size() > MAX_CACHE_ENTRIES;
        }
    };
    private final Set<BoardReservationService.BoardKey> occupiedAnchors = new HashSet<>();
    private final PerformanceMetricsCollector metrics;
    private volatile BoardReservationService reservations;

    public LocationDiscoveryService(PerformanceMetricsCollector metrics) {
        this.metrics = metrics;
    }

    public void setReservations(BoardReservationService reservations) {
        this.reservations = reservations;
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

    public void markOccupied(ServerLevel level, BlockPos pos) {
        if (level != null && pos != null) {
            occupiedAnchors.add(BoardReservationService.BoardKey.of(level, pos));
        }
    }

    public void markOccupied(BlockPos pos) {
        if (pos != null) {
            occupiedAnchors.add(BoardReservationService.BoardKey.of("minecraft:overworld", pos));
        }
    }

    public void releaseOccupied(ServerLevel level, BlockPos pos) {
        if (level != null && pos != null) {
            occupiedAnchors.remove(BoardReservationService.BoardKey.of(level, pos));
        }
    }

    public void releaseOccupied(BlockPos pos) {
        if (pos != null) {
            occupiedAnchors.removeIf(k -> k.x() == pos.getX() && k.y() == pos.getY() && k.z() == pos.getZ());
        }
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
        BoardReservationService resSvc = this.reservations;
        for (LocationAnchorSnapshot loc : candidates) {
            BlockPos anchor = new BlockPos(loc.x(), loc.y(), loc.z());
            if (!level.isLoaded(anchor)) continue;
            BoardReservationService.BoardKey key = BoardReservationService.BoardKey.of(level, anchor);
            if (occupiedAnchors.contains(key)) continue;
            if (resSvc != null && resSvc.isBoardReserved(key)) continue;
            if (!revalidateBoardCandidate(level, anchor, loc)) continue;
            if (!isSafeSpot(level, anchor)) continue;
            if (minSeatsNeeded > 0 && loc.seatCoords().size() < minSeatsNeeded && !isOpenStandingAllowed(loc.locationType())) {
                continue;
            }
            return Optional.of(loc);
        }
        return Optional.empty();
    }

    /**
     * Revalidates a cached tabletop bridge location live so broken or replaced boards are never returned.
     */
    private boolean revalidateBoardCandidate(ServerLevel level, BlockPos pos, LocationAnchorSnapshot loc) {
        if (loc == null) return false;
        String src = loc.blockKind();
        if ("table_top_craft".equals(src)) {
            for (TabletopBoardBridge bridge : boardBridges) {
                if (!bridge.bridgeId().equals(src)) continue;
                Optional<ResourceLocation> detected = bridge.detectBoardGame(level, pos);
                return detected.isPresent()
                        && detected.get().getPath().equals(loc.locationType())
                        && bridge.supportsManagedGame(detected.get());
            }
            return false;
        }
        if ("mcaactivities:chessboard".equals(src)) {
            return level.getBlockState(pos).is(ModBlocks.CHESSBOARD.get());
        }
        if ("mcaactivities:game_table".equals(src)) {
            return level.getBlockState(pos).is(ModBlocks.GAME_TABLE.get());
        }
        return true;
    }

    /**
     * Exact game-compatibility check for a physical bridge board.
     * Prevents a Connect Four or Tic-Tac-Toe board from scoring for Chess/Tavern Dice or vice versa.
     */
    public static boolean bridgeGameMatchesDesired(ResourceLocation detectedGame, Set<String> desiredTypes) {
        if (detectedGame == null) return false;
        if (desiredTypes == null || desiredTypes.isEmpty()) return true;
        String path = detectedGame.getPath();
        if ("chess".equals(path)) {
            return desiredTypes.contains("chess") || desiredTypes.contains("chessboard");
        }
        if ("connect_four".equals(path)) {
            return desiredTypes.contains("connect_four");
        }
        if ("tic_tac_toe".equals(path)) {
            return desiredTypes.contains("tic_tac_toe");
        }
        return desiredTypes.contains(path) || desiredTypes.contains(detectedGame.toString());
    }

    /** Finds nearby physical chess clocks within {@code radius} blocks of {@code boardPos} in loaded chunks. */
    public List<ClockCandidate> findNearbyClocks(ServerLevel level, BlockPos boardPos, int radius) {
        if (level == null || boardPos == null || !level.isLoaded(boardPos)) return List.of();
        int r = Math.max(1, Math.min(6, radius));
        List<ClockCandidate> found = new ArrayList<>();
        for (int dy = -1; dy <= 1; dy++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (dx == 0 && dy == 0 && dz == 0) continue;
                    BlockPos p = boardPos.offset(dx, dy, dz);
                    if (!level.isLoaded(p)) continue;
                    for (TabletopBoardBridge bridge : boardBridges) {
                        if (bridge.detectClock(level, p)) {
                            bridge.readClock(level, p).ifPresent(snap -> found.add(new ClockCandidate(p.immutable(), bridge, snap)));
                            break;
                        }
                    }
                }
            }
        }
        found.sort(Comparator.comparingDouble(c -> c.pos().distSqr(boardPos)));
        return found;
    }

    /**
     * Finds two opposite-side approach points (preferring real usable seats, falling back to collision-safe
     * standing positions) aligned with the board's horizontal facing so participants sit across from one another.
     */
    public List<LocationAnchorSnapshot.BlockCoord> findTabletopApproachSpots(ServerLevel level, BlockPos boardPos) {
        List<LocationAnchorSnapshot.BlockCoord> out = new ArrayList<>(2);
        if (level == null || boardPos == null || !level.isLoaded(boardPos)) return out;
        Direction facing = TableTopCraftBoardBridge.extractHorizontalFacing(level.getBlockState(boardPos));
        Direction[] sides = TableTopCraftGeometry.seatSides(facing); // [0]=White/P1, [1]=Black/P2

        for (Direction side : sides) {
            LocationAnchorSnapshot.BlockCoord spot = findBestSpotOnSide(level, boardPos, side);
            if (spot != null) {
                out.add(spot);
            }
        }
        // Fallback to perpendicular sides if an opposite side is completely walled off
        if (out.size() < 2) {
            for (Direction alt : new Direction[]{facing.getClockWise(), facing.getCounterClockWise()}) {
                if (out.size() >= 2) break;
                LocationAnchorSnapshot.BlockCoord spot = findBestSpotOnSide(level, boardPos, alt);
                if (spot != null) out.add(spot);
            }
        }
        return out;
    }

    private LocationAnchorSnapshot.BlockCoord findBestSpotOnSide(ServerLevel level, BlockPos boardPos, Direction side) {
        // 1. Prefer an actual seat (stair/slab/picnic) 1-2 blocks out on that side
        for (int dist = 1; dist <= 2; dist++) {
            for (int dy = 0; dy >= -1; dy--) {
                BlockPos cand = boardPos.relative(side, dist).offset(0, dy, 0);
                if (!level.isLoaded(cand)) continue;
                BlockState st = level.getBlockState(cand);
                if (isSeatableBlock(st) && hasHeadroom(level, cand.above())) {
                    return new LocationAnchorSnapshot.BlockCoord(cand.getX(), cand.getY(), cand.getZ(), yawToward(cand, boardPos));
                }
            }
        }
        // 2. Fallback to collision-safe standing tile 1-2 blocks out on that side
        for (int dist = 1; dist <= 2; dist++) {
            for (int dy = 0; dy >= -1; dy--) {
                BlockPos cand = boardPos.relative(side, dist).offset(0, dy, 0);
                if (!level.isLoaded(cand) || !level.isLoaded(cand.below())) continue;
                BlockState floor = level.getBlockState(cand.below());
                if (floor.isSolid() && !floor.is(Blocks.MAGMA_BLOCK) && !floor.is(Blocks.CACTUS)
                        && hasHeadroom(level, cand)) {
                    return new LocationAnchorSnapshot.BlockCoord(cand.getX(), cand.getY(), cand.getZ(), yawToward(cand, boardPos));
                }
            }
        }
        return null;
    }

    /** True if {@code boardPos} is in an allowed autonomous venue according to server policy. */
    public boolean isAllowedAutonomousBoardVenue(ServerLevel level, BlockPos boardPos) {
        String policy = "DESIGNATED_VENUES";
        try {
            policy = ActivitiesConfig.COMMON.autonomousVenuePolicy.get();
        } catch (IllegalStateException ignored) {
        }
        if ("ANY_IDLE".equals(policy)) return true;

        String dim = level.dimension().location().toString();
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        for (ActivitiesSavedData.PersistedMarker m : data.markers().values()) {
            if (!m.dimensionId().equals(dim)) continue;
            BlockPos mp = new BlockPos(m.x(), m.y(), m.z());
            int rad = Math.max(4, m.radius());
            if (mp.distSqr(boardPos) <= (double) rad * rad) {
                return true;
            }
        }
        if ("MARKED_ONLY".equals(policy)) {
            return false;
        }
        // DESIGNATED_VENUES: allow markers OR MCA village tavern/inn/library/town_center buildings
        // bounded to the building footprint (+2 porch margin), explicitly excluding private houses (MA-019).
        Optional<McaCompat.McaVillageView> village = McaCompat.findNearestVillage(level, boardPos, 48);
        if (village.isPresent()) {
            for (McaCompat.McaBuildingView b : village.get().buildings()) {
                String mapped = mapMcaBuildingType(b.type());
                if ("home".equals(mapped) && isWithinBuildingBounds(b, boardPos, 0)) {
                    return false; // Never autonomously claim a player's private house chessboard!
                }
            }
            for (McaCompat.McaBuildingView b : village.get().buildings()) {
                String mapped = mapMcaBuildingType(b.type());
                if (("tavern".equals(mapped) || "library".equals(mapped) || "village_square".equals(mapped))
                        && isWithinBuildingBounds(b, boardPos, 2)) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isWithinBuildingBounds(McaCompat.McaBuildingView b, BlockPos pos, int margin) {
        if (b == null || pos == null) return false;
        BlockPos p0 = b.pos0();
        BlockPos p1 = b.pos1();
        boolean hasBounds = p0 != null && p1 != null
                && !(p0.equals(BlockPos.ZERO) && p1.equals(BlockPos.ZERO))
                && !p0.equals(p1);
        if (hasBounds) {
            int minX = Math.min(p0.getX(), p1.getX()) - margin;
            int maxX = Math.max(p0.getX(), p1.getX()) + margin;
            int minY = Math.min(p0.getY(), p1.getY()) - margin;
            int maxY = Math.max(p0.getY(), p1.getY()) + margin;
            int minZ = Math.min(p0.getZ(), p1.getZ()) - margin;
            int maxZ = Math.max(p0.getZ(), p1.getZ()) + margin;
            return pos.getX() >= minX && pos.getX() <= maxX
                    && pos.getY() >= minY && pos.getY() <= maxY
                    && pos.getZ() >= minZ && pos.getZ() <= maxZ;
        }
        double fallbackR = 6.0 + margin;
        return b.center() != null && b.center().distSqr(pos) <= fallbackR * fallbackR;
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

        // 1. External API providers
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

        // 3. MCA Village buildings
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

        // 5. Fallback scenic / open-ground spot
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

        cache.entrySet().removeIf(e -> e.getValue().expiresTick() <= now);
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

                        // Table Top Craft / Bridge boards: STRICT exact game compatibility!
                        for (TabletopBoardBridge bridge : boardBridges) {
                            Optional<ResourceLocation> g = bridge.detectBoardGame(level, pos);
                            if (g.isPresent() && bridge.supportsManagedGame(g.get())
                                    && bridgeGameMatchesDesired(g.get(), desired)) {
                                List<LocationAnchorSnapshot.BlockCoord> seats = findTabletopApproachSpots(level, pos);
                                if (seats.isEmpty()) seats = findNearbySeats(level, pos, 3);
                                String boardLabel = switch (g.get().toString()) {
                                    case TabletopGameId.CHESS -> "Table Top Chessboard";
                                    case TabletopGameId.CONNECT_FOUR -> "Connect Four Board";
                                    case TabletopGameId.TIC_TAC_TOE -> "Tic-Tac-Toe Board";
                                    default -> "Game Board";
                                };
                                out.add(new ScoredLocation(95, new LocationAnchorSnapshot(
                                        dim, pos.getX(), pos.getY(), pos.getZ(),
                                        g.get().getPath(), bridge.bridgeId(), seats, boardLabel, settlementId)));
                            }
                        }

                        if (st.is(ModBlocks.CHESSBOARD.get()) && (desired.isEmpty() || desired.contains("chessboard") || desired.contains("chess"))) {
                            List<LocationAnchorSnapshot.BlockCoord> seats = findTabletopApproachSpots(level, pos);
                            if (seats.isEmpty()) seats = findNearbySeats(level, pos, 3);
                            out.add(new ScoredLocation(85, new LocationAnchorSnapshot(
                                    dim, pos.getX(), pos.getY(), pos.getZ(),
                                    "chessboard", "mcaactivities:chessboard", seats, "Chessboard", settlementId)));
                        } else if ((st.is(ModBlocks.GAME_TABLE.get()) || st.is(gameTablesTag()))
                                && (desired.isEmpty() || desired.contains("game_table") || desired.contains("tavern"))) {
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
        return hasHeadroom(level, pos.above()) || isSeatableBlock(st)
                || level.getBlockEntity(pos) != null;
    }

    private static boolean hasHeadroom(ServerLevel level, BlockPos headPos) {
        if (!level.isLoaded(headPos) || !level.isLoaded(headPos.above())) return false;
        return level.getBlockState(headPos).getCollisionShape(level, headPos).isEmpty()
                && level.getBlockState(headPos.above()).getCollisionShape(level, headPos.above()).isEmpty();
    }

    public static boolean isSeatableBlock(BlockState state) {
        if (state == null) return false;
        if (state.getBlock() instanceof StairBlock) {
            return state.hasProperty(StairBlock.HALF) && state.getValue(StairBlock.HALF) == Half.BOTTOM;
        }
        if (state.getBlock() instanceof SlabBlock) {
            return state.hasProperty(SlabBlock.TYPE) && state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
        }
        if (state.is(ModBlocks.PICNIC_BLANKET.get())) {
            return true;
        }
        return state.is(seatingTag());
    }

    private static float seatYaw(BlockState state) {
        if (state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.getValue(BlockStateProperties.HORIZONTAL_FACING).toYRot();
        }
        return 0f;
    }

    public static float yawToward(BlockPos from, BlockPos target) {
        double dx = target.getX() - from.getX();
        double dz = target.getZ() - from.getZ();
        return (float) (Math.atan2(-dx, dz) * (180.0 / Math.PI));
    }

    private static boolean isOpenStandingAllowed(String type) {
        return "fishing".equals(type) || "walk_path".equals(type) || "scenic_overlook".equals(type)
                || "garden".equals(type) || "village_square".equals(type) || "tavern".equals(type)
                || "chess".equals(type) || "chessboard".equals(type)
                || "connect_four".equals(type) || "tic_tac_toe".equals(type);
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
