package dev.otectus.mcaactivities.core.logistics;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * TTL-bounded exclusive reservation registry for ground {@code ItemEntity} targets and active
 * per-settlement collector counts. Prevents multiple villagers from racing to the same drop,
 * eliminates duplicate pickup attempts, and caps concurrent tidying workers per settlement.
 */
public final class ItemCollectionReservationTable {

    public record ItemClaim(UUID itemEntityId, UUID holderVillagerId, String settlementKey, long expiresTick) {}

    private final Map<UUID, ItemClaim> itemClaims = new HashMap<>();
    private final Map<UUID, Long> activeCollectors = new HashMap<>();
    private final Map<UUID, String> collectorSettlement = new HashMap<>();

    public synchronized boolean tryReserveItem(UUID itemEntityId,
                                               UUID villagerId,
                                               String settlementKey,
                                               long nowTick,
                                               long ttlTicks) {
        if (itemEntityId == null || villagerId == null) return false;
        long ttl = Math.max(40L, ttlTicks);
        ItemClaim existing = itemClaims.get(itemEntityId);
        if (existing != null && nowTick < existing.expiresTick() && !existing.holderVillagerId().equals(villagerId)) {
            return false;
        }
        itemClaims.put(itemEntityId, new ItemClaim(itemEntityId, villagerId,
                settlementKey == null ? "" : settlementKey, nowTick + ttl));
        return true;
    }

    public synchronized boolean isReservedByOther(UUID itemEntityId, UUID requesterId, long nowTick) {
        if (itemEntityId == null) return false;
        ItemClaim existing = itemClaims.get(itemEntityId);
        if (existing == null) return false;
        if (nowTick >= existing.expiresTick()) {
            itemClaims.remove(itemEntityId);
            return false;
        }
        return requesterId == null || !existing.holderVillagerId().equals(requesterId);
    }

    public synchronized void releaseItem(UUID itemEntityId, UUID villagerId) {
        if (itemEntityId == null) return;
        ItemClaim existing = itemClaims.get(itemEntityId);
        if (existing != null && (villagerId == null || existing.holderVillagerId().equals(villagerId))) {
            itemClaims.remove(itemEntityId);
        }
    }

    public synchronized boolean tryEnterCollectorSlot(UUID villagerId,
                                                      String settlementKey,
                                                      int maxPerSettlement,
                                                      long nowTick,
                                                      long ttlTicks) {
        if (villagerId == null) return false;
        String key = settlementKey == null ? "" : settlementKey;
        long ttl = Math.max(40L, ttlTicks);
        pruneExpiredCollectorsLocked(nowTick);
        if (activeCollectors.containsKey(villagerId)) {
            activeCollectors.put(villagerId, nowTick + ttl);
            collectorSettlement.put(villagerId, key);
            return true;
        }
        int activeInSettlement = 0;
        for (Map.Entry<UUID, String> e : collectorSettlement.entrySet()) {
            if (key.equals(e.getValue())) activeInSettlement++;
        }
        if (activeInSettlement >= Math.max(1, maxPerSettlement)) {
            return false;
        }
        activeCollectors.put(villagerId, nowTick + ttl);
        collectorSettlement.put(villagerId, key);
        return true;
    }

    public synchronized int activeCollectorsInSettlement(String settlementKey, long nowTick) {
        pruneExpiredCollectorsLocked(nowTick);
        String key = settlementKey == null ? "" : settlementKey;
        int count = 0;
        for (String s : collectorSettlement.values()) {
            if (key.equals(s)) count++;
        }
        return count;
    }

    public synchronized void releaseVillager(UUID villagerId) {
        if (villagerId == null) return;
        itemClaims.values().removeIf(c -> villagerId.equals(c.holderVillagerId()));
        activeCollectors.remove(villagerId);
        collectorSettlement.remove(villagerId);
    }

    public synchronized int pruneExpired(long nowTick) {
        int removed = 0;
        Iterator<Map.Entry<UUID, ItemClaim>> it = itemClaims.entrySet().iterator();
        while (it.hasNext()) {
            if (nowTick >= it.next().getValue().expiresTick()) {
                it.remove();
                removed++;
            }
        }
        removed += pruneExpiredCollectorsLocked(nowTick);
        return removed;
    }

    private int pruneExpiredCollectorsLocked(long nowTick) {
        int removed = 0;
        Iterator<Map.Entry<UUID, Long>> it = activeCollectors.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<UUID, Long> e = it.next();
            if (nowTick >= e.getValue()) {
                collectorSettlement.remove(e.getKey());
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public synchronized int activeItemReservationCount() {
        return itemClaims.size();
    }

    public synchronized int activeCollectorCount() {
        return activeCollectors.size();
    }

    public synchronized void clear() {
        itemClaims.clear();
        activeCollectors.clear();
        collectorSettlement.clear();
    }
}
