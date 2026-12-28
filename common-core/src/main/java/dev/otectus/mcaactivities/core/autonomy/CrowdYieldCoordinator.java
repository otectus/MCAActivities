package dev.otectus.mcaactivities.core.autonomy;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Deterministic crowd/doorway yielding coordinator and TTL-bounded shared destination claim registry.
 * Supports both exclusive claims (beds, crops) and bounded multi-slot claims (communal chests,
 * water points, cooking stations, shelters) to prevent doorway jams, workstation overcrowding,
 * and resource stampeding.
 */
public final class CrowdYieldCoordinator {

    public enum YieldDecision {
        /** This villager has right-of-way and should proceed normally. */
        PROCEED,
        /** Step laterally perpendicular to travel direction to let the higher-priority villager pass. */
        STEP_ASIDE,
        /** Pause briefly (15-25 ticks) outside a doorway or narrow passage while the other clears it. */
        WAIT_SHORT,
        /** Congestion has persisted; pick an alternative entrance, container, or route. */
        REROUTE_ALTERNATE
    }

    public record Claim(UUID holderId, String category, long expiresTick) {}

    /** Exclusive single-holder claims (beds, crops, berry bushes). */
    private final Map<String, Claim> claims = new HashMap<>();

    /** Bounded multi-holder slot claims (shared chests, water sources, cooking stations, shelters). */
    private final Map<String, Map<UUID, Claim>> sharedClaims = new HashMap<>();

    /**
     * Deterministically resolves right-of-way between two mutually obstructing villagers.
     * Guaranteed anti-symmetric: for any distinct pair (A, B), exactly one proceeds and one yields.
     */
    public static YieldDecision resolveMutualObstruction(UUID selfId,
                                                         VillagerPriorityTier selfTier,
                                                         boolean selfInDoorway,
                                                         UUID otherId,
                                                         VillagerPriorityTier otherTier,
                                                         boolean otherInDoorway,
                                                         int mutualBlockTicks) {
        if (selfId == null || otherId == null || selfId.equals(otherId)) {
            return YieldDecision.PROCEED;
        }
        boolean selfWins = hasRightOfWay(selfId, selfTier, selfInDoorway, otherId, otherTier, otherInDoorway);
        if (selfWins) {
            return YieldDecision.PROCEED;
        }
        if (mutualBlockTicks >= 40) {
            return YieldDecision.REROUTE_ALTERNATE;
        }
        if (otherInDoorway && !selfInDoorway) {
            return YieldDecision.WAIT_SHORT;
        }
        return YieldDecision.STEP_ASIDE;
    }

    public static boolean hasRightOfWay(UUID selfId,
                                        VillagerPriorityTier selfTier,
                                        boolean selfInDoorway,
                                        UUID otherId,
                                        VillagerPriorityTier otherTier,
                                        boolean otherInDoorway) {
        int rSelf = selfTier != null ? selfTier.rank() : VillagerPriorityTier.IDLE.rank();
        int rOther = otherTier != null ? otherTier.rank() : VillagerPriorityTier.IDLE.rank();
        if (rSelf != rOther) {
            return rSelf < rOther;
        }
        // Villager already inside the doorway clears it first so the outside villager doesn't trap them.
        if (selfInDoorway != otherInDoorway) {
            return selfInDoorway;
        }
        return selfId.compareTo(otherId) < 0;
    }

    /**
     * Attempts an exclusive claim on a single-user destination (bed, crop, berry bush) with a bounded TTL.
     * Re-claiming by the same holder refreshes the TTL.
     */
    public synchronized boolean tryClaim(String targetKey, UUID holderId, String category, long nowTick, long ttlTicks) {
        if (targetKey == null || holderId == null) return false;
        long ttl = Math.max(20L, ttlTicks);
        Claim existing = claims.get(targetKey);
        if (existing != null && nowTick < existing.expiresTick() && !existing.holderId().equals(holderId)) {
            return false;
        }
        claims.put(targetKey, new Claim(holderId, category == null ? "" : category, nowTick + ttl));
        return true;
    }

    public synchronized boolean isClaimedByOther(String targetKey, UUID requesterId, long nowTick) {
        Claim existing = claims.get(targetKey);
        if (existing == null) return false;
        if (nowTick >= existing.expiresTick()) {
            claims.remove(targetKey);
            return false;
        }
        return requesterId == null || !existing.holderId().equals(requesterId);
    }

    /**
     * Attempts to reserve one slot on a shared resource (chest, water well, cooking station, shelter)
     * up to {@code maxConcurrent} simultaneous users. Refreshes TTL if already held by {@code holderId}.
     */
    public synchronized boolean tryReserveSlot(String targetKey,
                                               UUID holderId,
                                               String category,
                                               int maxConcurrent,
                                               long nowTick,
                                               long ttlTicks) {
        if (targetKey == null || holderId == null) return false;
        int cap = Math.max(1, maxConcurrent);
        long ttl = Math.max(20L, ttlTicks);
        Map<UUID, Claim> holders = sharedClaims.computeIfAbsent(targetKey, k -> new HashMap<>());
        holders.values().removeIf(c -> nowTick >= c.expiresTick());
        if (!holders.containsKey(holderId) && holders.size() >= cap) {
            if (holders.isEmpty()) sharedClaims.remove(targetKey);
            return false;
        }
        holders.put(holderId, new Claim(holderId, category == null ? "" : category, nowTick + ttl));
        return true;
    }

    /**
     * Counts how many OTHER villagers currently hold an active reservation on {@code targetKey}.
     * Used to spread villagers across multiple chests, wells, cooking stations, and shelters.
     */
    public synchronized int countOtherClaimants(String targetKey, UUID requesterId, long nowTick) {
        if (targetKey == null) return 0;
        int total = 0;
        Claim excl = claims.get(targetKey);
        if (excl != null) {
            if (nowTick >= excl.expiresTick()) {
                claims.remove(targetKey);
            } else if (requesterId == null || !excl.holderId().equals(requesterId)) {
                total++;
            }
        }
        Map<UUID, Claim> holders = sharedClaims.get(targetKey);
        if (holders != null) {
            holders.values().removeIf(c -> nowTick >= c.expiresTick());
            if (holders.isEmpty()) {
                sharedClaims.remove(targetKey);
            } else {
                for (UUID id : holders.keySet()) {
                    if (requesterId == null || !id.equals(requesterId)) {
                        total++;
                    }
                }
            }
        }
        return total;
    }

    public synchronized void release(String targetKey, UUID holderId) {
        if (targetKey == null) return;
        Claim existing = claims.get(targetKey);
        if (existing != null && (holderId == null || existing.holderId().equals(holderId))) {
            claims.remove(targetKey);
        }
        Map<UUID, Claim> holders = sharedClaims.get(targetKey);
        if (holders != null) {
            if (holderId == null) {
                sharedClaims.remove(targetKey);
            } else {
                holders.remove(holderId);
                if (holders.isEmpty()) sharedClaims.remove(targetKey);
            }
        }
    }

    public synchronized void releaseAllForHolder(UUID holderId) {
        if (holderId == null) return;
        claims.values().removeIf(c -> holderId.equals(c.holderId()));
        Iterator<Map.Entry<String, Map<UUID, Claim>>> it = sharedClaims.entrySet().iterator();
        while (it.hasNext()) {
            Map<UUID, Claim> holders = it.next().getValue();
            holders.remove(holderId);
            if (holders.isEmpty()) it.remove();
        }
    }

    public synchronized int pruneExpired(long nowTick) {
        int removed = 0;
        Iterator<Map.Entry<String, Claim>> it = claims.entrySet().iterator();
        while (it.hasNext()) {
            if (nowTick >= it.next().getValue().expiresTick()) {
                it.remove();
                removed++;
            }
        }
        Iterator<Map.Entry<String, Map<UUID, Claim>>> sit = sharedClaims.entrySet().iterator();
        while (sit.hasNext()) {
            Map<UUID, Claim> holders = sit.next().getValue();
            int before = holders.size();
            holders.values().removeIf(c -> nowTick >= c.expiresTick());
            removed += before - holders.size();
            if (holders.isEmpty()) sit.remove();
        }
        return removed;
    }

    public synchronized int activeClaimCount() {
        int count = claims.size();
        for (Map<UUID, Claim> holders : sharedClaims.values()) {
            count += holders.size();
        }
        return count;
    }

    public synchronized void clear() {
        claims.clear();
        sharedClaims.clear();
    }
}
