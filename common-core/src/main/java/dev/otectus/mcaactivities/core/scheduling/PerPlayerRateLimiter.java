package dev.otectus.mcaactivities.core.scheduling;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Token-bucket rate limiter protecting server endpoints from packet or invitation spam.
 */
public final class PerPlayerRateLimiter {
    private static final class Bucket {
        double tokens;
        long lastTick;
    }

    private final double maxTokens;
    private final double refillPerTick;
    private final Map<UUID, Bucket> buckets = new ConcurrentHashMap<>();

    public PerPlayerRateLimiter(double maxTokens, double refillPerTick) {
        this.maxTokens = Math.max(1.0, maxTokens);
        this.refillPerTick = Math.max(0.01, refillPerTick);
    }

    public boolean tryConsume(UUID playerId, long serverTick) {
        return tryConsume(playerId, serverTick, 1.0);
    }

    public boolean tryConsume(UUID playerId, long serverTick, double cost) {
        if (playerId == null) {
            return false;
        }
        Bucket b = buckets.computeIfAbsent(playerId, ignored -> {
            Bucket fresh = new Bucket();
            fresh.tokens = maxTokens;
            fresh.lastTick = serverTick;
            return fresh;
        });
        synchronized (b) {
            long elapsed = Math.max(0L, serverTick - b.lastTick);
            b.tokens = Math.min(maxTokens, b.tokens + elapsed * refillPerTick);
            b.lastTick = serverTick;
            if (b.tokens >= cost) {
                b.tokens -= cost;
                return true;
            }
            return false;
        }
    }

    public void remove(UUID playerId) {
        if (playerId != null) {
            buckets.remove(playerId);
        }
    }

    public void clear() {
        buckets.clear();
    }
}
