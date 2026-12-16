package dev.otectus.mcaactivities.social;

import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.api.event.ActivityEvent;
import net.minecraftforge.common.MinecraftForge;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Publishes ActivityEvents onto the Forge bus with deduplication and bounded re-entrancy guards
 * to prevent infinite cross-mod listener loops.
 */
public final class ActivityEventDispatcher {
    private static final int MAX_DEDUP_KEYS = 512;
    private static final int MAX_REENTRANCY_DEPTH = 4;

    private final Deque<String> recentKeys = new ArrayDeque<>();
    private final Set<String> recentKeySet = new HashSet<>();
    private final ThreadLocal<Integer> depth = ThreadLocal.withInitial(() -> 0);

    public synchronized boolean publish(String dedupKey, ActivityEvent event) {
        if (event == null) {
            return false;
        }
        int curDepth = depth.get();
        if (curDepth >= MAX_REENTRANCY_DEPTH) {
            McaActivitiesMod.LOGGER.debug("Suppressed re-entrant event {} at depth {}", event.getClass().getSimpleName(), curDepth);
            return false;
        }
        if (dedupKey != null && !dedupKey.isBlank()) {
            if (recentKeySet.contains(dedupKey)) {
                return false;
            }
            while (recentKeys.size() >= MAX_DEDUP_KEYS) {
                String oldest = recentKeys.removeFirst();
                recentKeySet.remove(oldest);
            }
            recentKeys.addLast(dedupKey);
            recentKeySet.add(dedupKey);
        }

        depth.set(curDepth + 1);
        try {
            MinecraftForge.EVENT_BUS.post(event);
            return true;
        } catch (Throwable t) {
            McaActivitiesMod.LOGGER.debug("External subscriber threw on {}: {}", event.getClass().getSimpleName(), t.toString());
            return false;
        } finally {
            depth.set(curDepth);
        }
    }

    public static UUID newEventId() {
        return UUID.randomUUID();
    }

    public synchronized void clear() {
        recentKeys.clear();
        recentKeySet.clear();
    }
}
