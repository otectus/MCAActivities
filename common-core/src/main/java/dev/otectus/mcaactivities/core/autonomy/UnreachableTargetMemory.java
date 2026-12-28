package dev.otectus.mcaactivities.core.autonomy;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bounded per-villager LRU+TTL memory of temporarily unreachable destinations.
 * Prevents repeatedly attempting failed routes while invalidating promptly when
 * nearby blocks change (e.g., player opens a path, breaks a wall, or builds a bridge).
 */
public final class UnreachableTargetMemory {
    public static final int DEFAULT_MAX_ENTRIES = 32;
    public static final long BASE_COOLDOWN_TICKS = 400L;   // 20s first failure
    public static final long MAX_COOLDOWN_TICKS = 3600L;   // 3m cap

    public record Entry(int x, int y, int z, long expiryTick, int failureCount) {}

    private final int maxEntries;
    private final LinkedHashMap<Long, Entry> entries;

    public UnreachableTargetMemory() {
        this(DEFAULT_MAX_ENTRIES);
    }

    public UnreachableTargetMemory(int maxEntries) {
        this.maxEntries = Math.max(4, maxEntries);
        this.entries = new LinkedHashMap<>(16, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, Entry> eldest) {
                return size() > UnreachableTargetMemory.this.maxEntries;
            }
        };
    }

    public static long packKey(int x, int y, int z) {
        return (((long) x & 0x3FFFFFFL) << 38)
                | (((long) z & 0x3FFFFFFL) << 12)
                | ((long) y & 0xFFFL);
    }

    public void markUnreachable(int x, int y, int z, long nowTick) {
        long key = packKey(x, y, z);
        Entry prev = entries.get(key);
        int failures = (prev != null && prev.expiryTick() > nowTick) ? prev.failureCount() + 1 : 1;
        long shift = Math.min(3, failures - 1);
        long cooldown = Math.min(MAX_COOLDOWN_TICKS, BASE_COOLDOWN_TICKS << shift);
        entries.put(key, new Entry(x, y, z, nowTick + cooldown, failures));
    }

    public void markUnreachable(int x, int y, int z, long nowTick, long customCooldownTicks) {
        long key = packKey(x, y, z);
        Entry prev = entries.get(key);
        int failures = (prev != null && prev.expiryTick() > nowTick) ? prev.failureCount() + 1 : 1;
        long clamped = Math.max(40L, Math.min(MAX_COOLDOWN_TICKS, customCooldownTicks));
        entries.put(key, new Entry(x, y, z, nowTick + clamped, failures));
    }

    public boolean isUnreachable(int x, int y, int z, long nowTick) {
        long key = packKey(x, y, z);
        Entry entry = entries.get(key);
        if (entry == null) {
            return false;
        }
        if (nowTick >= entry.expiryTick()) {
            entries.remove(key);
            return false;
        }
        return true;
    }

    public void clearTarget(int x, int y, int z) {
        entries.remove(packKey(x, y, z));
    }

    /**
     * Invalidates all cached unreachable targets within Manhattan/Euclidean radius of a world edit
     * so villagers respond dynamically when obstacles are removed or paths are added.
     */
    public int invalidateNear(int bx, int by, int bz, int radius) {
        if (entries.isEmpty()) return 0;
        int rSq = radius * radius;
        int removed = 0;
        Iterator<Map.Entry<Long, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            int dx = e.x() - bx;
            int dy = e.y() - by;
            int dz = e.z() - bz;
            if (dx * dx + dy * dy + dz * dz <= rSq) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public int pruneExpired(long nowTick) {
        if (entries.isEmpty()) return 0;
        int removed = 0;
        Iterator<Map.Entry<Long, Entry>> it = entries.entrySet().iterator();
        while (it.hasNext()) {
            if (nowTick >= it.next().getValue().expiryTick()) {
                it.remove();
                removed++;
            }
        }
        return removed;
    }

    public int size() {
        return entries.size();
    }

    public void clear() {
        entries.clear();
    }
}
