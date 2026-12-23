package dev.otectus.mcaactivities.core.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Bounded, deduplicated ring buffer summarizing recent completed tabletop matches.
 */
public final class MatchHistoryBuffer {
    public record Summary(
            UUID matchId,
            String gameId,
            List<String> participantNames,
            String outcomeText,
            int totalMovesOrRounds,
            long completedTick,
            long elapsedActiveTicks,
            String sidesText,
            String endReason
    ) {
        public Summary(UUID matchId, String gameId, List<String> participantNames,
                       String outcomeText, int totalMovesOrRounds, long completedTick) {
            this(matchId, gameId, participantNames, outcomeText, totalMovesOrRounds,
                    completedTick, 0L, "", "");
        }

        public Summary {
            participantNames = participantNames == null ? List.of() : List.copyOf(participantNames);
            outcomeText = outcomeText == null ? "" : outcomeText;
            sidesText = sidesText == null ? "" : sidesText;
            endReason = endReason == null ? "" : endReason;
        }
    }

    private int maxEntries;
    private final Deque<Summary> entries = new ArrayDeque<>();
    private final Set<UUID> seenMatchIds = new LinkedHashSet<>();

    public MatchHistoryBuffer(int maxEntries) {
        this.maxEntries = Math.max(1, maxEntries);
    }

    public synchronized int getMaxEntries() {
        return maxEntries;
    }

    public synchronized void setMaxEntries(int maxEntries) {
        this.maxEntries = Math.max(1, maxEntries);
        while (entries.size() > this.maxEntries) {
            Summary removed = entries.removeFirst();
            if (removed.matchId() != null) {
                seenMatchIds.remove(removed.matchId());
            }
        }
    }

    public synchronized boolean record(Summary summary) {
        if (summary == null) {
            return false;
        }
        if (summary.matchId() != null && !seenMatchIds.add(summary.matchId())) {
            return false;
        }
        while (entries.size() >= maxEntries) {
            Summary removed = entries.removeFirst();
            if (removed.matchId() != null) {
                seenMatchIds.remove(removed.matchId());
            }
        }
        entries.addLast(summary);
        return true;
    }

    public synchronized boolean containsMatch(UUID matchId) {
        return matchId != null && seenMatchIds.contains(matchId);
    }

    public synchronized List<Summary> snapshot() {
        return new ArrayList<>(entries);
    }

    public synchronized void clear() {
        entries.clear();
        seenMatchIds.clear();
    }
}
