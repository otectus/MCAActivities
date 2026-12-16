package dev.otectus.mcaactivities.core.game;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

/**
 * Bounded ring buffer summarizing recent completed tabletop matches.
 */
public final class MatchHistoryBuffer {
    public record Summary(
            UUID matchId,
            String gameId,
            List<String> participantNames,
            String outcomeText,
            int totalMovesOrRounds,
            long completedTick
    ) {
        public Summary {
            participantNames = List.copyOf(participantNames);
        }
    }

    private final int maxEntries;
    private final Deque<Summary> entries = new ArrayDeque<>();

    public MatchHistoryBuffer(int maxEntries) {
        this.maxEntries = Math.max(1, maxEntries);
    }

    public synchronized void record(Summary summary) {
        if (summary == null) {
            return;
        }
        while (entries.size() >= maxEntries) {
            entries.removeFirst();
        }
        entries.addLast(summary);
    }

    public synchronized List<Summary> snapshot() {
        return new ArrayList<>(entries);
    }

    public synchronized void clear() {
        entries.clear();
    }
}
