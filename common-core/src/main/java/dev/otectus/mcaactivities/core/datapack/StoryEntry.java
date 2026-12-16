package dev.otectus.mcaactivities.core.datapack;

import java.util.List;

/**
 * Authored or verified historical storytelling entry.
 */
public record StoryEntry(
        String id,
        ProvenanceType provenance,
        String category,
        String titleKey,
        List<String> lineKeys,
        int minParticipants,
        int weight
) {
    public enum ProvenanceType {
        /** Grounded folktale or campfire tale clearly distinct from personal player/NPC deeds. */
        FICTIONAL_FOLKTALE,
        /** Real remembered experience backed by verified history. */
        HISTORICAL_EXPERIENCE
    }

    public StoryEntry {
        lineKeys = List.copyOf(lineKeys);
    }
}
