package dev.otectus.mcaactivities.preference;

import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.compat.CanonicalActorIds;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/**
 * Manages lazy-initialized, persistent NPC recreational preference profiles,
 * consuming MCA Reborn, Conversations, Townstead, datapack profession defaults (MA-021),
 * canonical MobCompat actor identities (XM-014), and external providers when available.
 */
public final class PreferenceManager {
    public interface ContextSupplement {
        Set<String> conversationInterests(LivingEntity npc);
        String culturalTag(ServerLevel level, LivingEntity npc);
    }

    private final List<McaActivitiesApi.PreferenceProvider> externalProviders = new CopyOnWriteArrayList<>();
    private final List<McaActivitiesApi.CulturalContextProvider> culturalProviders = new CopyOnWriteArrayList<>();
    private volatile ContextSupplement contextSupplement;
    private volatile Function<String, Map<String, Double>> professionDefaultsLookup;

    public void registerPreferenceProvider(McaActivitiesApi.PreferenceProvider provider) {
        if (provider != null) externalProviders.add(provider);
    }

    public void registerCulturalProvider(McaActivitiesApi.CulturalContextProvider provider) {
        if (provider != null) culturalProviders.add(provider);
    }

    public void setContextSupplement(ContextSupplement supplement) {
        this.contextSupplement = supplement;
    }

    public void setProfessionDefaultsLookup(Function<String, Map<String, Double>> lookup) {
        this.professionDefaultsLookup = lookup;
    }

    public NpcPreferenceProfile getOrCreate(ServerLevel level, LivingEntity npc) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        UUID canonicalId = CanonicalActorIds.of(npc);
        NpcPreferenceProfile existing = data.preferences().get(canonicalId);
        if (existing != null) {
            return existing;
        }
        // Backward-compatible migration fallback for pre-XM-014 raw entity UUIDs
        if (!canonicalId.equals(npc.getUUID())) {
            NpcPreferenceProfile legacy = data.preferences().get(npc.getUUID());
            if (legacy != null) {
                return legacy;
            }
        }
        String personality = McaCompat.getPersonalityName(npc);
        String profession = McaCompat.getProfessionId(npc);
        Set<String> traits = McaCompat.getTraitIds(npc);
        Set<String> convInterests = contextSupplement == null ? Set.of() : contextSupplement.conversationInterests(npc);
        String cultural = resolveCulturalTag(level, npc);
        Map<String, Double> profDefaults = professionDefaultsLookup == null
                ? Map.of() : professionDefaultsLookup.apply(profession);

        NpcPreferenceProfile created = NpcPreferenceProfile.createSeeded(
                canonicalId, personality, profession, traits, convInterests, cultural, profDefaults);

        for (McaActivitiesApi.PreferenceProvider p : externalProviders) {
            try {
                Map<String, Double> adj = p.preferenceAdjustments(npc);
                if (adj != null) {
                    adj.forEach((axis, val) -> created.putBaseline(axis, created.weight(axis) + val));
                }
            } catch (Throwable ignored) {
            }
        }
        data.preferences().put(canonicalId, created);
        data.setDirty();
        return created;
    }

    public void recordExperienceAndDiscover(ServerLevel level, LivingEntity npc, List<UUID> players,
                                            ActivityDefinitionSpec spec, double enjoyment) {
        NpcPreferenceProfile profile = getOrCreate(level, npc);
        if (ActivitiesConfig.COMMON.enablePreferenceEvolution.get()) {
            profile.recordPositiveExperience(spec.id(), spec.preferenceAxes(), enjoyment);
        } else {
            profile.putActivityCount(spec.id(), profile.getActivityCountsView().getOrDefault(spec.id(), 0) + 1);
        }
        if (!spec.preferenceAxes().isEmpty() && players != null) {
            String bestAxis = profile.strongestAxis(spec.preferenceAxes());
            for (UUID playerId : players) {
                profile.markInterestDiscovered(playerId, bestAxis);
            }
        }
        ActivitiesSavedData.get(level.getServer()).setDirty();
    }

    public String resolveCulturalTag(ServerLevel level, LivingEntity npc) {
        for (McaActivitiesApi.CulturalContextProvider cp : culturalProviders) {
            try {
                var tag = cp.culturalTag(level, npc);
                if (tag.isPresent() && !tag.get().isBlank()) return tag.get();
            } catch (Throwable ignored) {
            }
        }
        if (contextSupplement != null) {
            String tag = contextSupplement.culturalTag(level, npc);
            if (tag != null && !tag.isBlank()) return tag;
        }
        return "";
    }
}
