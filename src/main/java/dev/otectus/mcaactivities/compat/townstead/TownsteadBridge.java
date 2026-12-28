package dev.otectus.mcaactivities.compat.townstead;

import com.aetherianartificer.townstead.api.v1.TownsteadApiV1;
import com.aetherianartificer.townstead.api.v1.model.BuildingSnapshot;
import com.aetherianartificer.townstead.api.v1.model.VillageSnapshot;
import dev.otectus.mcaactivities.McaActivitiesMod;
import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Optional integration bridge to Townstead API v1.
 *
 * <p>Townstead 0.7.x has no {@code api.v1} package; there this bridge reports
 * {@link IntegrationStatusRegistry.Status#UNAVAILABLE_API} and the mod runs standalone.
 */
public final class TownsteadBridge {
    /**
     * External trigger of {@code data/mcaactivities/chronicle_event/gathering.json}. Townstead records
     * nothing for a key no template listens to, so the two must match.
     */
    public static final String GATHERING_KEY = "mcaactivities:gathering";

    private final Set<String> reportedFailures = ConcurrentHashMap.newKeySet();
    private boolean available;

    public void init(IntegrationStatusRegistry statusRegistry, LocationDiscoveryService locations) {
        if (!ModList.get().isLoaded("townstead")) {
            statusRegistry.record("townstead", "Townstead",
                    IntegrationStatusRegistry.Status.NOT_INSTALLED, "Standalone mode active");
            return;
        }
        if (!ActivitiesConfig.COMMON.enableTownsteadIntegration.get()) {
            statusRegistry.record("townstead", "Townstead",
                    IntegrationStatusRegistry.Status.DISABLED_BY_CONFIG, "Disabled in config");
            return;
        }
        try {
            TownsteadApiV1 api = TownsteadApiV1.get();
            locations.registerLocationProvider((level, center, radius, desiredTypes) ->
                    discoverBuildings(api, level, center, radius, desiredTypes));
            available = true;
            statusRegistry.record("townstead", "Townstead",
                    IntegrationStatusRegistry.Status.ACTIVE,
                    "API v" + api.getApiVersion() + " (" + api.getModVersion() + ")");
        } catch (NoClassDefFoundError missing) {
            available = false;
            statusRegistry.record("townstead", "Townstead",
                    IntegrationStatusRegistry.Status.UNAVAILABLE_API, "This Townstead has no public API v1 (added in 0.8.0)");
        } catch (Throwable t) {
            available = false;
            reportOnce("startup", t);
            statusRegistry.record("townstead", "Townstead",
                    IntegrationStatusRegistry.Status.ERROR, t.getClass().getSimpleName());
        }
    }

    public boolean isAvailable() {
        return available && ActivitiesConfig.COMMON.enableTownsteadIntegration.get();
    }

    public boolean isInBusyTownsteadScheduleOrHangout(LivingEntity npc) {
        if (!isAvailable() || npc == null) return false;
        try {
            TownsteadApiV1 api = TownsteadApiV1.get();
            if (api.hangouts().visit(npc).isPresent()) {
                return true;
            }
            var snapOpt = api.villagers().snapshot(npc);
            if (snapOpt.isPresent()) {
                var snap = snapOpt.get();
                if (snap.needs() != null) {
                    var n = snap.needs();
                    if (n.inCrisis() || n.collapsed()
                            || n.hunger() <= 60
                            || (n.thirstSimulated() && n.thirst() <= 12)
                            || n.energy() <= 8) {
                        return true;
                    }
                }
                if (snap.schedule() != null) {
                    String act = snap.schedule().currentActivity();
                    if ("WORK".equalsIgnoreCase(act) || "REST".equalsIgnoreCase(act)) {
                        return true;
                    }
                }
            }
        } catch (Throwable t) {
            reportOnce("schedule", t);
        }
        return false;
    }

    public record LifeAndScheduleInfo(boolean senior, boolean nocturnal, String currentActivity) {
        public static final LifeAndScheduleInfo NONE = new LifeAndScheduleInfo(false, false, "");
    }

    public record BuildingInfo(int id, String type, String family, BlockPos center, BlockPos min, BlockPos max, boolean complete) {}

    public record VillageBoundsInfo(int id, BlockPos center, BlockPos min, BlockPos max, int rangeMargin) {}

    public Optional<BuildingInfo> findBuildingAt(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) return Optional.empty();
        try {
            return TownsteadApiV1.get().villages().buildingAt(level, pos)
                    .map(b -> new BuildingInfo(b.id(),
                            b.type() == null ? "" : b.type(),
                            b.family() == null ? "" : b.family(),
                            b.center(), b.min(), b.max(), b.complete()));
        } catch (Throwable t) {
            reportOnce("building_at", t);
            return Optional.empty();
        }
    }

    public Set<String> getStorageRolesAt(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) return Set.of();
        try {
            Set<String> roles = TownsteadApiV1.get().work().storageRolesAt(level, pos);
            return roles == null ? Set.of() : Set.copyOf(roles);
        } catch (Throwable t) {
            reportOnce("storage_roles_at", t);
            return Set.of();
        }
    }

    public Optional<String> getWorksiteBindingAt(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) return Optional.empty();
        try {
            return TownsteadApiV1.get().work().worksiteAt(level, pos)
                    .map(w -> w.binding() == null ? "" : w.binding().toString())
                    .filter(s -> !s.isBlank());
        } catch (Throwable t) {
            reportOnce("worksite_at", t);
            return Optional.empty();
        }
    }

    public Optional<VillageBoundsInfo> findVillageBounds(ServerLevel level, BlockPos pos) {
        if (!isAvailable() || level == null || pos == null) return Optional.empty();
        try {
            var villages = TownsteadApiV1.get().villages();
            Optional<VillageSnapshot> snap = villages.within(level, pos);
            if (snap.isEmpty()) {
                snap = villages.nearest(level, pos);
            }
            return snap.map(v -> new VillageBoundsInfo(
                    v.id().villageId(), v.center(), v.min(), v.max(), Math.max(0, v.rangeMargin())));
        } catch (Throwable t) {
            reportOnce("village_bounds", t);
            return Optional.empty();
        }
    }

    public LifeAndScheduleInfo getLifeAndScheduleInfo(LivingEntity npc) {
        if (!isAvailable() || npc == null) return LifeAndScheduleInfo.NONE;
        try {
            var snapOpt = TownsteadApiV1.get().villagers().snapshot(npc);
            if (snapOpt.isEmpty()) return LifeAndScheduleInfo.NONE;
            var snap = snapOpt.get();
            boolean senior = snap.senior();
            String act = snap.schedule() != null && snap.schedule().currentActivity() != null
                    ? snap.schedule().currentActivity() : "";
            boolean nocturnal = false;
            if (snap.schedule() != null && snap.schedule().templateId() != null) {
                String tid = snap.schedule().templateId().toLowerCase(Locale.ROOT);
                if (tid.contains("nocturnal") || tid.contains("night")) nocturnal = true;
            }
            if (!nocturnal && snap.expressedAlleles() != null) {
                for (String a : snap.expressedAlleles()) {
                    if (a != null) {
                        String low = a.toLowerCase(Locale.ROOT);
                        if (low.contains("nocturnal") || low.contains("night_owl")) {
                            nocturnal = true;
                            break;
                        }
                    }
                }
            }
            return new LifeAndScheduleInfo(senior, nocturnal, act);
        } catch (Throwable t) {
            reportOnce("life_schedule", t);
            return LifeAndScheduleInfo.NONE;
        }
    }

    public Optional<String> getCulturalRoot(LivingEntity npc) {
        if (!isAvailable() || npc == null) return Optional.empty();
        try {
            return TownsteadApiV1.get().villagers().snapshot(npc)
                    .map(s -> s.rootId() == null ? "" : s.rootId())
                    .filter(s -> !s.isBlank());
        } catch (Throwable t) {
            reportOnce("culture", t);
            return Optional.empty();
        }
    }

    // Townstead serializes all headline arguments as strings. Select a localized headline
    // for each built-in group activity so the client can translate the entire sentence.
    static final java.util.Set<String> GROUP_HEADLINES = java.util.Set.of(
            "sit_together", "take_a_walk", "share_meal", "fishing_together", "picnic",
            "scenic_relaxation", "campfire_gathering", "tavern_gathering", "storytelling",
            "family_gathering", "tavern_dice");

    static String gatheringTrigger(String activityId, String titleKey) {
        if (activityId == null || !activityId.startsWith("mcaactivities:")) return GATHERING_KEY;
        String path = activityId.substring("mcaactivities:".length());
        return GROUP_HEADLINES.contains(path) && ("activity.mcaactivities." + path).equals(titleKey)
                ? GATHERING_KEY + "_" + path : GATHERING_KEY;
    }

    public void emitMajorChronicle(ServerLevel level, LivingEntity host, LivingEntity guest,
                                   String activityId, String titleKey, double enjoyment) {
        if (!isAvailable() || level == null || host == null) return;
        try {
            String trigger = gatheringTrigger(activityId, titleKey);
            var params = GATHERING_KEY.equals(trigger)
                    ? Map.of("activity", Component.translatable(titleKey).getString(), "activity_id", activityId)
                    : Map.of("activity_id", activityId);
            TownsteadApiV1.get().chronicles().emit(level, host, guest, trigger, (float) enjoyment, params);
        } catch (Throwable t) {
            reportOnce("chronicle", t);
        }
    }

    /** One warning per kind of failure: these run on schedules and would otherwise repeat for every villager. */
    private void reportOnce(String operation, Throwable t) {
        if (reportedFailures.add(operation)) {
            McaActivitiesMod.LOGGER.warn("Townstead integration failed ({}); continuing without it", operation, t);
        }
    }

    private List<McaActivitiesApi.ActivityLocationMatch> discoverBuildings(TownsteadApiV1 api,
                                                                           ServerLevel level,
                                                                           BlockPos center,
                                                                           int radius,
                                                                           Set<String> desiredTypes) {
        if (!isAvailable()) return List.of();
        List<McaActivitiesApi.ActivityLocationMatch> out = new ArrayList<>();
        try {
            Optional<VillageSnapshot> nearOpt = api.villages().nearest(level, center);
            if (nearOpt.isEmpty()) return out;
            for (BuildingSnapshot b : api.villages().buildings(level.getServer(), nearOpt.get().id())) {
                if (!b.complete() || b.center().distSqr(center) > (double) radius * radius) continue;
                String mapped = mapBuildingType(b.type(), b.family());
                if (mapped == null || (!desiredTypes.isEmpty() && !desiredTypes.contains(mapped))) continue;
                out.add(new McaActivitiesApi.ActivityLocationMatch(
                        ResourceLocation.fromNamespaceAndPath("mcaactivities", mapped),
                        b.center(),
                        List.of(b.center()),
                        b.type() + " (Townstead)",
                        "townstead",
                        35));
            }
        } catch (Throwable t) {
            reportOnce("buildings", t);
        }
        return out;
    }

    public static String mapBuildingType(String type, String family) {
        String s = ((type == null ? "" : type) + " " + (family == null ? "" : family)).toLowerCase(Locale.ROOT);
        if (s.contains("tavern") || s.contains("inn") || s.contains("pub")) return "tavern";
        if (s.contains("garden") || s.contains("greenhouse") || s.contains("park")) return "garden";
        if (s.contains("dining") || s.contains("kitchen") || s.contains("bakery") || s.contains("hall")) return "dining_area";
        if (s.contains("library") || s.contains("study")) return "library";
        if (s.contains("smithy") || s.contains("workshop") || s.contains("forge")) return "workshop";
        if (s.contains("square") || s.contains("plaza") || s.contains("bell")) return "village_square";
        if (s.contains("house") || s.contains("home")) return "home";
        return null;
    }
}
