package dev.otectus.mcaactivities.ai.overhaul;

import dev.otectus.mcaactivities.compat.CompatHub;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.compat.townstead.TownsteadDeepBridge;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.autonomy.SettlementShortagePlanner;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.Nameable;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComposterBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraftforge.common.capabilities.ForgeCapabilities;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Bounded, chunk-safe, TTL-cached &amp; debounced settlement resource scanner and supply tracker.
 *
 * <p>Uses {@link LevelChunk#getBlockEntities()} for containers, beds, and heat block-entities plus
 * air-section-skipping chunk-section scans for crops, berry bushes, and water sources so rescans
 * stay sub-millisecond and never force-load chunks or storm on player block edits.
 */
public final class SettlementSurvivalCoordinator {
    /** Minimum spacing between dirty-triggered rescans so rapid building/harvesting never causes scan storms. */
    private static final long MIN_DIRTY_RESCAN_INTERVAL_TICKS = 80L;

    public record StorageMetadata(
            String buildingType,
            String buildingFamily,
            Set<String> buildingStorageRoles,
            Set<String> blockStorageRoles,
            Set<String> blockCategoryHints,
            Set<String> nearbyWorkstations
    ) {
        public static final StorageMetadata EMPTY = new StorageMetadata("", "", Set.of(), Set.of(), Set.of(), Set.of());
    }

    public static final class SettlementCache {
        public final String key;
        public final String dimId;
        public final BlockPos center;
        public long lastScanTick = Long.MIN_VALUE;
        public boolean dirty;

        public final List<BlockPos> communalContainers = new ArrayList<>();
        public final Map<BlockPos, StorageMetadata> storageMeta = new HashMap<>();
        public final List<BlockPos> composters = new ArrayList<>();
        public final List<BlockPos> disposalReceptacles = new ArrayList<>();
        public final List<BlockPos> waterSources = new ArrayList<>();
        public final List<BlockPos> cookingStations = new ArrayList<>();
        public final List<BlockPos> matureCrops = new ArrayList<>();
        public final List<BlockPos> berryBushes = new ArrayList<>();
        public final List<BlockPos> availableBeds = new ArrayList<>();
        public final List<BlockPos> shelterSpots = new ArrayList<>();

        public CompatHub.SettlementBoundsBox settlementBounds;
        public int readyFoodCount;
        public int rawFoodCount;
        public int drinkItemCount;
        public int seedReserveCount;
        public int population;
        public int hungryVillagers;
        public int thirstyVillagers;

        public final Map<UUID, SettlementShortagePlanner.Duty> activeDuties = new ConcurrentHashMap<>();

        SettlementCache(String key, String dimId, BlockPos center) {
            this.key = key;
            this.dimId = dimId;
            this.center = center;
        }

        public boolean isWithinSettlementBounds(BlockPos pos, int extraMargin) {
            if (pos == null) return false;
            if (settlementBounds != null) {
                return settlementBounds.contains(pos, extraMargin);
            }
            int maxR = Math.max(24, ActivitiesConfig.COMMON.settlementScanRadius.get()) + Math.max(0, extraMargin);
            int dx = pos.getX() - center.getX();
            int dz = pos.getZ() - center.getZ();
            return dx * dx + dz * dz <= maxR * maxR;
        }

        public SettlementShortagePlanner.SupplySnapshot snapshot() {
            return new SettlementShortagePlanner.SupplySnapshot(
                    Math.max(1, population),
                    readyFoodCount,
                    rawFoodCount,
                    drinkItemCount,
                    waterSources.size(),
                    matureCrops.size(),
                    cookingStations.size(),
                    availableBeds.size(),
                    hungryVillagers,
                    thirstyVillagers
            );
        }

        public int countActiveDuty(SettlementShortagePlanner.Duty duty) {
            int count = 0;
            for (SettlementShortagePlanner.Duty d : activeDuties.values()) {
                if (d == duty) count++;
            }
            return count;
        }

        public void evictHarvestedCrop(BlockPos pos) {
            if (pos != null) matureCrops.remove(pos);
        }

        public void evictDepletedWater(BlockPos pos) {
            if (pos != null) waterSources.remove(pos);
        }

        public void evictBerryBush(BlockPos pos) {
            if (pos != null) berryBushes.remove(pos);
        }
    }

    private final Map<String, SettlementCache> caches = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastBuildingScanTick = new ConcurrentHashMap<>();

    public SettlementCache getOrScan(ServerLevel level, BlockPos nearPos, CompatHub compatHub) {
        long now = level.getGameTime();
        String dimId = level.dimension().location().toString();
        Optional<McaCompat.McaVillageView> villageOpt = McaCompat.findNearestVillage(level, nearPos, 64);

        String key;
        BlockPos anchor;
        if (villageOpt.isPresent()) {
            key = dimId + ":v:" + villageOpt.get().id();
            anchor = villageOpt.get().center();
            if (anchor.equals(BlockPos.ZERO) || !level.isLoaded(anchor)) {
                anchor = nearPos;
            }
        } else {
            int gx = Math.floorDiv(nearPos.getX(), 32);
            int gz = Math.floorDiv(nearPos.getZ(), 32);
            key = dimId + ":g:" + gx + ":" + gz;
            anchor = nearPos;
        }

        final BlockPos resolvedAnchor = anchor;
        SettlementCache cache = caches.computeIfAbsent(key, k -> new SettlementCache(k, dimId, resolvedAnchor));
        long ttl = ActivitiesConfig.COMMON.settlementScanIntervalTicks.get();
        boolean neverScanned = cache.lastScanTick == Long.MIN_VALUE;
        boolean ttlExpired = !neverScanned && (now - cache.lastScanTick >= ttl);
        boolean dirtyDue = !neverScanned && cache.dirty && (now - cache.lastScanTick >= MIN_DIRTY_RESCAN_INTERVAL_TICKS);
        if (neverScanned || ttlExpired || dirtyDue) {
            rescan(level, cache, resolvedAnchor, compatHub, now);
        }
        return cache;
    }

    public Map<String, SettlementCache> allCaches() {
        return caches;
    }

    /**
     * Debounced invalidation called on world block edits so rapid construction/farming never causes rescan storms.
     */
    public void markDirtyNear(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        String dimId = level.dimension().location().toString();
        for (SettlementCache c : caches.values()) {
            if (dimId.equals(c.dimId) && c.center.distSqr(pos) <= 48.0 * 48.0) {
                c.dirty = true;
            }
        }
    }

    /**
     * Immediate cache invalidation (used by commands and deterministic tests).
     */
    public void invalidateNear(ServerLevel level, BlockPos pos) {
        if (level == null || pos == null) return;
        String dimId = level.dimension().location().toString();
        for (SettlementCache c : caches.values()) {
            if (dimId.equals(c.dimId) && c.center.distSqr(pos) <= 48.0 * 48.0) {
                c.lastScanTick = Long.MIN_VALUE;
                c.dirty = true;
            }
        }
    }

    public void releaseMob(UUID mobId) {
        if (mobId == null) return;
        lastBuildingScanTick.remove(mobId);
        for (SettlementCache c : caches.values()) {
            c.activeDuties.remove(mobId);
        }
    }

    public void clearAll() {
        caches.clear();
        lastBuildingScanTick.clear();
    }

    /**
     * Helps newly generated villages establish an MCA home/building link even when
     * MCA's {@code enableAutoScanByDefault} is false, without force-loading chunks.
     */
    public void ensureFreshVillageBootstrapped(ServerLevel level, Mob mob) {
        if (level == null || mob == null || !McaCompat.isMcaVillager(mob)) return;
        long now = level.getGameTime();
        Long last = lastBuildingScanTick.get(mob.getUUID());
        if (last != null && now - last < 2400L) return;
        lastBuildingScanTick.put(mob.getUUID(), now);

        if (McaCompat.getHomePos(mob).isEmpty()) {
            McaCompat.trySeekHome(mob);
        }
    }

    private void rescan(ServerLevel level, SettlementCache cache, BlockPos center, CompatHub compatHub, long now) {
        cache.lastScanTick = now;
        cache.dirty = false;
        cache.communalContainers.clear();
        cache.storageMeta.clear();
        cache.composters.clear();
        cache.disposalReceptacles.clear();
        cache.waterSources.clear();
        cache.cookingStations.clear();
        cache.matureCrops.clear();
        cache.berryBushes.clear();
        cache.availableBeds.clear();
        cache.shelterSpots.clear();
        cache.readyFoodCount = 0;
        cache.rawFoodCount = 0;
        cache.drinkItemCount = 0;
        cache.seedReserveCount = 0;

        int radius = Math.min(32, ActivitiesConfig.COMMON.settlementScanRadius.get());
        int radiusSq = radius * radius;
        int vRange = 8;
        int minY = Math.max(level.getMinBuildHeight() + 1, center.getY() - vRange);
        int maxY = Math.min(level.getMaxBuildHeight() - 2, center.getY() + vRange);

        // Resolve authentic settlement bounds (Townstead -> MCA Reborn village buildings -> Kingdoms -> standalone)
        Optional<McaCompat.McaVillageView> mcaVillage = McaCompat.findNearestVillage(level, center, 64);
        cache.settlementBounds = resolveSettlementBounds(level, center, radius, mcaVillage, compatHub);

        // 1. Population & live needs census
        List<LivingEntity> residents = McaCompat.getNearbyVillageResidents(level, center, radius + 12.0);
        if (residents.isEmpty()) {
            residents = new ArrayList<>(level.getEntitiesOfClass(
                    net.minecraft.world.entity.npc.AbstractVillager.class,
                    new net.minecraft.world.phys.AABB(center).inflate(radius + 12.0),
                    LivingEntity::isAlive));
        }
        cache.population = Math.max(1, residents.size());
        int hungry = 0;
        int thirsty = 0;
        for (LivingEntity le : residents) {
            TownsteadDeepBridge.DeepNeedsView nv = TownsteadDeepBridge.readNeeds(le);
            if (nv.available()) {
                if (nv.isProactiveHunger()) hungry++;
                if (nv.isProactiveThirst()) thirsty++;
            }
        }
        cache.hungryVillagers = hungry;
        cache.thirstyVillagers = thirsty;

        // 2. Fast chunk-indexed scan (zero chunk loading!)
        int minChunkX = (center.getX() - radius) >> 4;
        int maxChunkX = (center.getX() + radius) >> 4;
        int minChunkZ = (center.getZ() - radius) >> 4;
        int maxChunkZ = (center.getZ() + radius) >> 4;

        Set<BlockPos> seenCooking = new HashSet<>();
        Set<BlockPos> seenDisposal = new HashSet<>();
        List<Map.Entry<BlockPos, String>> foundWorkstations = new ArrayList<>();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        boolean allowNamedDisposal = ActivitiesConfig.COMMON.allowNamedDisposalContainers.get();

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cz = minChunkZ; cz <= maxChunkZ; cz++) {
                LevelChunk chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) continue;

                // 2a. Fast O(#blockEntities) pass for beds, communal storage containers, and heat block entities
                for (Map.Entry<BlockPos, BlockEntity> entry : chunk.getBlockEntities().entrySet()) {
                    BlockPos bp = entry.getKey();
                    int dy = bp.getY() - center.getY();
                    if (dy < -vRange || dy > vRange) continue;
                    int dx = bp.getX() - center.getX();
                    int dz = bp.getZ() - center.getZ();
                    if (dx * dx + dz * dz > radiusSq) continue;

                    BlockEntity be = entry.getValue();
                    if (be == null || be.isRemoved()) continue;
                    BlockState state = be.getBlockState();

                    if (state.getBlock() instanceof BedBlock) {
                        if (state.getValue(BedBlock.PART) == BedPart.HEAD
                                && !state.getValue(BedBlock.OCCUPIED)
                                && !LockAndAccessGuard.isBlockLocked(level, bp, compatHub)
                                && cache.availableBeds.size() < 48) {
                            cache.availableBeds.add(bp.immutable());
                        }
                        continue;
                    }

                    if (NavigationTags.isUsableCookingStation(state) && cache.cookingStations.size() < 24) {
                        BlockPos imm = bp.immutable();
                        if (seenCooking.add(imm)) {
                            cache.cookingStations.add(imm);
                        }
                    }

                    String wsId = classifyWorkstationId(state);
                    if (wsId != null && foundWorkstations.size() < 96) {
                        foundWorkstations.add(Map.entry(bp.immutable(), wsId));
                    }

                    // Designated disposal block-entity or custom-named Trash/Waste container
                    boolean isNamedTrash = allowNamedDisposal && be instanceof Nameable nameable
                            && nameable.hasCustomName()
                            && LogisticsTags.isNamedDisposalContainer(nameable.getCustomName().getString());
                    if ((LogisticsTags.isDesignatedDisposalBlock(state) || isNamedTrash)
                            && !LockAndAccessGuard.isBlockLocked(level, bp, compatHub)
                            && !TownsteadDeepBridge.isPrivate(level, bp)
                            && cache.disposalReceptacles.size() < 16) {
                        BlockPos imm = bp.immutable();
                        if (seenDisposal.add(imm)) {
                            cache.disposalReceptacles.add(imm);
                        }
                        continue;
                    }

                    if (!NavigationTags.isDisallowedStorage(state)
                            && !TownsteadDeepBridge.isStorageDenied(state)
                            && isInspectableStorage(be)
                            && !LockAndAccessGuard.isBlockLocked(level, bp, compatHub)
                            && !TownsteadDeepBridge.isPrivate(level, bp)
                            && cache.communalContainers.size() < 48) {
                        BlockPos imm = bp.immutable();
                        cache.communalContainers.add(imm);
                        tallyContainerSupplies(be, cache);
                    }
                }

                // 2b. Air-section-skipping chunk-section pass for crops, berry bushes, water sources & non-BE stoves
                LevelChunkSection[] sections = chunk.getSections();
                int minSec = Math.max(0, level.getSectionIndex(minY));
                int maxSec = Math.min(sections.length - 1, level.getSectionIndex(maxY));
                int chunkMinX = cx << 4;
                int chunkMinZ = cz << 4;
                int xStart = Math.max(0, (center.getX() - radius) - chunkMinX);
                int xEnd = Math.min(15, (center.getX() + radius) - chunkMinX);
                int zStart = Math.max(0, (center.getZ() - radius) - chunkMinZ);
                int zEnd = Math.min(15, (center.getZ() + radius) - chunkMinZ);

                for (int si = minSec; si <= maxSec; si++) {
                    LevelChunkSection section = sections[si];
                    if (section == null || section.hasOnlyAir()) continue;
                    int secBaseY = level.getSectionYFromSectionIndex(si) << 4;
                    int yStart = Math.max(0, minY - secBaseY);
                    int yEnd = Math.min(15, maxY - secBaseY);

                    for (int lx = xStart; lx <= xEnd; lx++) {
                        int bx = chunkMinX + lx;
                        int dx = bx - center.getX();
                        for (int lz = zStart; lz <= zEnd; lz++) {
                            int bz = chunkMinZ + lz;
                            int dz = bz - center.getZ();
                            if (dx * dx + dz * dz > radiusSq) continue;

                            for (int ly = yStart; ly <= yEnd; ly++) {
                                BlockState state = section.getBlockState(lx, ly, lz);
                                if (state.isAir()) continue;
                                int by = secBaseY + ly;

                                if (state.getBlock() instanceof CropBlock crop) {
                                    if (crop.isMaxAge(state) && cache.matureCrops.size() < 64) {
                                        cache.matureCrops.add(new BlockPos(bx, by, bz));
                                    }
                                    continue;
                                }

                                if (state.getBlock() instanceof SweetBerryBushBlock) {
                                    if (state.getValue(SweetBerryBushBlock.AGE) >= 2 && cache.berryBushes.size() < 24) {
                                        cache.berryBushes.add(new BlockPos(bx, by, bz));
                                    }
                                    continue;
                                }

                                if (NavigationTags.isWaterSourceBlock(state)) {
                                    cursor.set(bx, by, bz);
                                    boolean clean = NavigationTags.isCleanWaterBlock(state);
                                    if ((clean || hasAdjacentDryStandingTile(level, cursor))
                                            && cache.waterSources.size() < 32) {
                                        cache.waterSources.add(cursor.immutable());
                                    }
                                    continue;
                                }

                                if (state.getBlock() instanceof ComposterBlock) {
                                    BlockPos imm = new BlockPos(bx, by, bz);
                                    if (!LockAndAccessGuard.isBlockLocked(level, imm, compatHub)
                                            && !TownsteadDeepBridge.isPrivate(level, imm)
                                            && cache.composters.size() < 24) {
                                        cache.composters.add(imm);
                                    }
                                    if (foundWorkstations.size() < 96) {
                                        foundWorkstations.add(Map.entry(imm, "minecraft:composter"));
                                    }
                                    continue;
                                }

                                if (!state.hasBlockEntity() && LogisticsTags.isDesignatedDisposalBlock(state)
                                        && cache.disposalReceptacles.size() < 16) {
                                    BlockPos imm = new BlockPos(bx, by, bz);
                                    if (!LockAndAccessGuard.isBlockLocked(level, imm, compatHub)
                                            && !TownsteadDeepBridge.isPrivate(level, imm)
                                            && seenDisposal.add(imm)) {
                                        cache.disposalReceptacles.add(imm);
                                    }
                                    continue;
                                }

                                if (!state.hasBlockEntity()) {
                                    String nonBeWs = classifyWorkstationId(state);
                                    if (nonBeWs != null && foundWorkstations.size() < 96) {
                                        foundWorkstations.add(Map.entry(new BlockPos(bx, by, bz), nonBeWs));
                                    }
                                }

                                if (!state.hasBlockEntity() && NavigationTags.isUsableCookingStation(state)
                                        && cache.cookingStations.size() < 24) {
                                    BlockPos imm = new BlockPos(bx, by, bz);
                                    if (seenCooking.add(imm)) {
                                        cache.cookingStations.add(imm);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Prioritize clean water sources (cauldrons/wells/sinks) ahead of raw open water
        cache.waterSources.sort(Comparator
                .comparing((BlockPos p) -> !NavigationTags.isCleanWaterBlock(level.getBlockState(p)))
                .thenComparingDouble(p -> p.distSqr(center)));

        // Sample indoor sheltered standing positions near beds, containers, or crafting stations
        collectShelters(level, cache, compatHub);

        // Enrich discovered communal containers with building assignments, Townstead roles & nearby workstations
        for (BlockPos containerPos : cache.communalContainers) {
            cache.storageMeta.put(containerPos,
                    buildStorageMetadata(level, containerPos, mcaVillage, foundWorkstations, compatHub));
        }
    }

    private static CompatHub.SettlementBoundsBox resolveSettlementBounds(ServerLevel level,
                                                                         BlockPos center,
                                                                         int fallbackRadius,
                                                                         Optional<McaCompat.McaVillageView> mcaVillage,
                                                                         CompatHub compatHub) {
        if (compatHub != null) {
            Optional<CompatHub.SettlementBoundsBox> ts = compatHub.findTownsteadVillageBounds(level, center);
            if (ts.isPresent()) return ts.get();
        }
        if (mcaVillage.isPresent() && !mcaVillage.get().buildings().isEmpty()) {
            int minX = center.getX() - 16, maxX = center.getX() + 16;
            int minY = center.getY() - 8, maxY = center.getY() + 12;
            int minZ = center.getZ() - 16, maxZ = center.getZ() + 16;
            for (McaCompat.McaBuildingView b : mcaVillage.get().buildings()) {
                minX = Math.min(minX, Math.min(b.pos0().getX(), b.pos1().getX()));
                maxX = Math.max(maxX, Math.max(b.pos0().getX(), b.pos1().getX()));
                minY = Math.min(minY, Math.min(b.pos0().getY(), b.pos1().getY()));
                maxY = Math.max(maxY, Math.max(b.pos0().getY(), b.pos1().getY()));
                minZ = Math.min(minZ, Math.min(b.pos0().getZ(), b.pos1().getZ()));
                maxZ = Math.max(maxZ, Math.max(b.pos0().getZ(), b.pos1().getZ()));
            }
            return new CompatHub.SettlementBoundsBox(minX, minY, minZ, maxX, maxY, maxZ, 8);
        }
        if (compatHub != null) {
            Optional<CompatHub.SettlementBoundsBox> kg = compatHub.findKingdomsSettlementBounds(level, center);
            if (kg.isPresent()) return kg.get();
        }
        int r = Math.max(fallbackRadius, ActivitiesConfig.COMMON.collectionRadius.get());
        return new CompatHub.SettlementBoundsBox(
                center.getX() - r, center.getY() - 16, center.getZ() - r,
                center.getX() + r, center.getY() + 24, center.getZ() + r, 0);
    }

    private static StorageMetadata buildStorageMetadata(ServerLevel level,
                                                        BlockPos pos,
                                                        Optional<McaCompat.McaVillageView> mcaVillage,
                                                        List<Map.Entry<BlockPos, String>> workstations,
                                                        CompatHub compatHub) {
        String buildingType = "";
        String buildingFamily = "";
        Set<String> buildingRoles = new LinkedHashSet<>();
        Set<String> blockRoles = new LinkedHashSet<>();
        Set<String> categoryHints = new LinkedHashSet<>();
        Set<String> nearbyWs = new LinkedHashSet<>();

        if (compatHub != null) {
            Optional<CompatHub.BuildingContext> tsBuilding = compatHub.findTownsteadBuildingAt(level, pos);
            if (tsBuilding.isPresent()) {
                buildingType = tsBuilding.get().type().toLowerCase(Locale.ROOT);
                buildingFamily = tsBuilding.get().family().toLowerCase(Locale.ROOT);
                buildingRoles.addAll(TownsteadDeepBridge.getBuildingStorageRoles(buildingType));
            }
            for (String role : compatHub.getTownsteadStorageRolesAt(level, pos)) {
                if (role != null && !role.isBlank()) blockRoles.add(role.toLowerCase(Locale.ROOT));
            }
            compatHub.getTownsteadWorksiteBindingAt(level, pos).ifPresent(wb -> buildingRoles.add(wb.toLowerCase(Locale.ROOT)));
        }

        if (buildingType.isEmpty() && mcaVillage.isPresent()) {
            for (McaCompat.McaBuildingView b : mcaVillage.get().buildings()) {
                int minX = Math.min(b.pos0().getX(), b.pos1().getX()) - 1;
                int maxX = Math.max(b.pos0().getX(), b.pos1().getX()) + 1;
                int minY = Math.min(b.pos0().getY(), b.pos1().getY()) - 1;
                int maxY = Math.max(b.pos0().getY(), b.pos1().getY()) + 1;
                int minZ = Math.min(b.pos0().getZ(), b.pos1().getZ()) - 1;
                int maxZ = Math.max(b.pos0().getZ(), b.pos1().getZ()) + 1;
                if (pos.getX() >= minX && pos.getX() <= maxX
                        && pos.getY() >= minY && pos.getY() <= maxY
                        && pos.getZ() >= minZ && pos.getZ() <= maxZ) {
                    buildingType = b.type() == null ? "" : b.type().toLowerCase(Locale.ROOT);
                    buildingRoles.addAll(TownsteadDeepBridge.getBuildingStorageRoles(buildingType));
                    break;
                }
            }
        }

        BlockState state = level.getBlockState(pos);
        blockRoles.addAll(TownsteadDeepBridge.getBlockStorageRoles(state));
        if (state.is(LogisticsTags.FOOD_STORAGE_BLOCKS)) categoryHints.add("food_storage");
        if (state.is(LogisticsTags.VALUABLE_STORAGE_BLOCKS)) categoryHints.add("valuable_storage");
        if (state.is(LogisticsTags.WORKSHOP_STORAGE_BLOCKS)) categoryHints.add("workshop_storage");

        for (Map.Entry<BlockPos, String> ws : workstations) {
            if (ws.getKey().distSqr(pos) <= 36.0) {
                nearbyWs.add(ws.getValue());
            }
        }

        return new StorageMetadata(
                buildingType,
                buildingFamily,
                Set.copyOf(buildingRoles),
                Set.copyOf(blockRoles),
                Set.copyOf(categoryHints),
                Set.copyOf(nearbyWs)
        );
    }

    private static String classifyWorkstationId(BlockState state) {
        if (state == null || state.isAir()) return null;
        Block b = state.getBlock();
        if (b == Blocks.SMOKER || b == Blocks.BLAST_FURNACE || b == Blocks.FURNACE
                || b == Blocks.CAMPFIRE || b == Blocks.SOUL_CAMPFIRE
                || b == Blocks.SMITHING_TABLE || b == Blocks.GRINDSTONE
                || b == Blocks.ANVIL || b == Blocks.CHIPPED_ANVIL || b == Blocks.DAMAGED_ANVIL
                || b == Blocks.STONECUTTER || b == Blocks.CRAFTING_TABLE
                || b == Blocks.LOOM || b == Blocks.LECTERN || b == Blocks.CARTOGRAPHY_TABLE
                || b == Blocks.FLETCHING_TABLE || b == Blocks.BREWING_STAND
                || b == Blocks.CAULDRON || b == Blocks.WATER_CAULDRON
                || b == Blocks.ENCHANTING_TABLE || b == Blocks.BELL
                || b == Blocks.FARMLAND || b == Blocks.HAY_BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            return id != null ? id.toString().toLowerCase(Locale.ROOT) : null;
        }
        if (NavigationTags.isUsableCookingStation(state)) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(b);
            return id != null ? id.toString().toLowerCase(Locale.ROOT) : "cooking_station";
        }
        return null;
    }

    private static void collectShelters(ServerLevel level, SettlementCache cache, CompatHub compatHub) {
        List<BlockPos> seeds = new ArrayList<>();
        seeds.addAll(cache.availableBeds);
        seeds.addAll(cache.communalContainers);
        seeds.addAll(cache.cookingStations);

        for (BlockPos seed : seeds) {
            if (cache.shelterSpots.size() >= 16) break;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    if (dx == 0 && dz == 0) continue;
                    BlockPos cand = seed.offset(dx, 0, dz);
                    if (!level.isLoaded(cand)) continue;
                    if (SafePositionValidator.hasSolidRoofOverhead(level, cand)
                            && SafePositionValidator.isSafeStandingPos(level, null, cand, compatHub)) {
                        cache.shelterSpots.add(cand.immutable());
                        break;
                    }
                }
                if (cache.shelterSpots.size() >= 16) break;
            }
        }
    }

    private static boolean hasAdjacentDryStandingTile(ServerLevel level, BlockPos waterPos) {
        int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
        for (int[] d : dirs) {
            BlockPos bank = waterPos.offset(d[0], 0, d[1]);
            BlockPos bankUp = waterPos.offset(d[0], 1, d[1]);
            if (level.isLoaded(bank) && level.getBlockState(bank).getFluidState().isEmpty()
                    && !level.getBlockState(bank).getCollisionShape(level, bank).isEmpty()
                    && level.isLoaded(bankUp) && level.getBlockState(bankUp).getCollisionShape(level, bankUp).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    public static boolean isInspectableStorage(BlockEntity be) {
        if (be instanceof Container) return true;
        return be.getCapability(ForgeCapabilities.ITEM_HANDLER).isPresent();
    }

    private static void tallyContainerSupplies(BlockEntity be, SettlementCache cache) {
        if (be instanceof Container container) {
            int size = container.getContainerSize();
            for (int i = 0; i < size; i++) {
                tallyStack(container.getItem(i), cache);
            }
            return;
        }
        be.getCapability(ForgeCapabilities.ITEM_HANDLER).ifPresent(handler -> {
            int slots = handler.getSlots();
            for (int i = 0; i < slots; i++) {
                tallyStack(handler.getStackInSlot(i), cache);
            }
        });
    }

    private static void tallyStack(ItemStack stack, SettlementCache cache) {
        if (stack == null || stack.isEmpty()) return;
        if (TownsteadDeepBridge.isDrinkItem(stack)) {
            cache.drinkItemCount += stack.getCount();
        }
        if (VillagerSurvivalController.isSafeReadyFood(stack)) {
            cache.readyFoodCount += stack.getCount();
        } else if (VillagerSurvivalController.isCookableRawFood(stack) || stack.is(Items.WHEAT)) {
            cache.rawFoodCount += stack.getCount();
        }
        if (stack.is(LogisticsTags.FORGE_SEEDS) || stack.is(LogisticsTags.C_SEEDS)
                || stack.is(Items.WHEAT_SEEDS) || stack.is(Items.BEETROOT_SEEDS)
                || stack.is(Items.MELON_SEEDS) || stack.is(Items.PUMPKIN_SEEDS)
                || stack.is(Items.CARROT) || stack.is(Items.POTATO)) {
            cache.seedReserveCount += stack.getCount();
        }
    }
}
