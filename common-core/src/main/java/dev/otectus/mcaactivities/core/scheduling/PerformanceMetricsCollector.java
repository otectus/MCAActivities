package dev.otectus.mcaactivities.core.scheduling;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Lightweight nanosecond metrics collector for activity scheduling, AI latency, and tick overhead.
 */
public final class PerformanceMetricsCollector {
    private long tickSamples;
    private long totalTickNanos;
    private long maxTickNanos;
    private long schedulerRuns;
    private long totalSchedulerNanos;
    private long chessSearches;
    private long totalChessSearchMillis;
    private long maxChessSearchMillis;
    private long locationCacheHits;
    private long locationCacheMisses;

    public void recordServerTick(long elapsedNanos) {
        tickSamples++;
        totalTickNanos += Math.max(0L, elapsedNanos);
        if (elapsedNanos > maxTickNanos) {
            maxTickNanos = elapsedNanos;
        }
    }

    public void recordSchedulerRun(long elapsedNanos) {
        schedulerRuns++;
        totalSchedulerNanos += Math.max(0L, elapsedNanos);
    }

    public void recordChessSearch(long elapsedMillis) {
        chessSearches++;
        totalChessSearchMillis += Math.max(0L, elapsedMillis);
        if (elapsedMillis > maxChessSearchMillis) {
            maxChessSearchMillis = elapsedMillis;
        }
    }

    public void recordLocationCache(boolean hit) {
        if (hit) {
            locationCacheHits++;
        } else {
            locationCacheMisses++;
        }
    }

    public double averageTickMicros() {
        return tickSamples == 0 ? 0.0 : (totalTickNanos / (double) tickSamples) / 1000.0;
    }

    public double maxTickMicros() {
        return maxTickNanos / 1000.0;
    }

    public double averageSchedulerMicros() {
        return schedulerRuns == 0 ? 0.0 : (totalSchedulerNanos / (double) schedulerRuns) / 1000.0;
    }

    public double averageChessSearchMillis() {
        return chessSearches == 0 ? 0.0 : totalChessSearchMillis / (double) chessSearches;
    }

    public long getMaxChessSearchMillis() { return maxChessSearchMillis; }
    public long getTickSamples() { return tickSamples; }
    public long getSchedulerRuns() { return schedulerRuns; }
    public long getChessSearches() { return chessSearches; }
    public long getLocationCacheHits() { return locationCacheHits; }
    public long getLocationCacheMisses() { return locationCacheMisses; }

    public Map<String, String> snapshotMap() {
        Map<String, String> out = new LinkedHashMap<>();
        out.put("tick_samples", Long.toString(tickSamples));
        out.put("avg_tick_us", String.format("%.2f", averageTickMicros()));
        out.put("max_tick_us", String.format("%.2f", maxTickMicros()));
        out.put("scheduler_runs", Long.toString(schedulerRuns));
        out.put("avg_scheduler_us", String.format("%.2f", averageSchedulerMicros()));
        out.put("chess_searches", Long.toString(chessSearches));
        out.put("avg_chess_ms", String.format("%.2f", averageChessSearchMillis()));
        out.put("max_chess_ms", Long.toString(maxChessSearchMillis));
        out.put("location_cache_hits", Long.toString(locationCacheHits));
        out.put("location_cache_misses", Long.toString(locationCacheMisses));
        return out;
    }

    public void reset() {
        tickSamples = 0L;
        totalTickNanos = 0L;
        maxTickNanos = 0L;
        schedulerRuns = 0L;
        totalSchedulerNanos = 0L;
        chessSearches = 0L;
        totalChessSearchMillis = 0L;
        maxChessSearchMillis = 0L;
        locationCacheHits = 0L;
        locationCacheMisses = 0L;
    }
}
