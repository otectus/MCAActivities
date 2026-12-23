package dev.otectus.mcaactivities.social;

import dev.otectus.mcaactivities.activity.ActivityManager;
import dev.otectus.mcaactivities.activity.ActivityRegistryImpl;
import dev.otectus.mcaactivities.api.FutureContracts;
import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.api.TabletopBoardBridge;
import dev.otectus.mcaactivities.invitation.InvitationManager;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.location.SeatingService;
import dev.otectus.mcaactivities.preference.PreferenceManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Concrete implementation of {@link McaActivitiesApi.Backend} installed at mod setup.
 */
public final class ApiBackendImpl implements McaActivitiesApi.Backend {
    private final ActivityRegistryImpl registry;
    private final LocationDiscoveryService locations;
    private final SeatingService seating;
    private final PreferenceManager preferences;
    private final InvitationManager invitations;
    private final ActivityManager activities;

    private final List<McaActivitiesApi.EligibilityPredicate> eligibilityPredicates = new CopyOnWriteArrayList<>();
    private final List<McaActivitiesApi.SocialConsequenceHandler> consequenceHandlers = new CopyOnWriteArrayList<>();
    private final List<McaActivitiesApi.MemorySink> memorySinks = new CopyOnWriteArrayList<>();
    private final List<McaActivitiesApi.ExternalScheduleProvider> scheduleProviders = new CopyOnWriteArrayList<>();
    private final List<FutureContracts.FestivalContract> festivalContracts = new CopyOnWriteArrayList<>();
    private final List<FutureContracts.GuildCommerceContract> guildContracts = new CopyOnWriteArrayList<>();
    private final List<FutureContracts.ReligiousActivityContract> religiousContracts = new CopyOnWriteArrayList<>();
    private final List<FutureContracts.WorkshopMentorshipContract> workshopContracts = new CopyOnWriteArrayList<>();
    private final List<FutureContracts.ChroniclePublisherContract> chronicleContracts = new CopyOnWriteArrayList<>();
    private final List<FutureContracts.SkillRecreationContract> skillContracts = new CopyOnWriteArrayList<>();

    public ApiBackendImpl(ActivityRegistryImpl registry,
                          LocationDiscoveryService locations,
                          SeatingService seating,
                          PreferenceManager preferences,
                          InvitationManager invitations,
                          ActivityManager activities) {
        this.registry = registry;
        this.locations = locations;
        this.seating = seating;
        this.preferences = preferences;
        this.invitations = invitations;
        this.activities = activities;
    }

    @Override
    public int apiVersion() {
        return McaActivitiesApi.API_VERSION;
    }

    @Override
    public Set<ResourceLocation> registeredActivities() {
        return registry.all().stream().map(s -> ResourceLocation.parse(s.id())).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Set<ResourceLocation> registeredCategories() {
        return registry.categories().stream().map(ResourceLocation::parse).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Set<ResourceLocation> registeredGames() {
        return registry.gameIds().stream().map(ResourceLocation::parse).collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public void registerCategory(ResourceLocation id) {
        if (id != null) registry.registerCategory(id.toString());
    }

    @Override
    public void registerLocationProvider(McaActivitiesApi.LocationProvider provider) {
        locations.registerLocationProvider(provider);
    }

    @Override
    public void registerSeatingProvider(McaActivitiesApi.SeatingProvider provider) {
        seating.registerProvider(provider);
    }

    @Override
    public void registerPreferenceProvider(McaActivitiesApi.PreferenceProvider provider) {
        preferences.registerPreferenceProvider(provider);
    }

    @Override
    public void registerInvitationProvider(McaActivitiesApi.InvitationProvider provider) {
        invitations.registerProvider(provider);
    }

    @Override
    public void registerEligibilityPredicate(McaActivitiesApi.EligibilityPredicate predicate) {
        if (predicate != null) eligibilityPredicates.add(predicate);
    }

    @Override
    public void registerSocialConsequenceHandler(McaActivitiesApi.SocialConsequenceHandler handler) {
        if (handler != null) consequenceHandlers.add(handler);
    }

    @Override
    public void registerMemorySink(McaActivitiesApi.MemorySink sink) {
        if (sink != null) memorySinks.add(sink);
    }

    @Override
    public void registerExternalScheduleProvider(McaActivitiesApi.ExternalScheduleProvider provider) {
        if (provider != null) scheduleProviders.add(provider);
    }

    @Override
    public void registerCulturalContextProvider(McaActivitiesApi.CulturalContextProvider provider) {
        preferences.registerCulturalProvider(provider);
    }

    @Override
    public void registerTabletopBoardBridge(TabletopBoardBridge bridge) {
        locations.registerBoardBridge(bridge);
    }

    @Override
    public void registerTabletopGameDescriptor(McaActivitiesApi.TabletopGameDescriptor descriptor) {
        registry.registerGame(descriptor);
    }

    @Override
    public void registerFestivalContract(FutureContracts.FestivalContract contract) {
        if (contract != null) festivalContracts.add(contract);
    }

    @Override
    public void registerGuildCommerceContract(FutureContracts.GuildCommerceContract contract) {
        if (contract != null) guildContracts.add(contract);
    }

    @Override
    public void registerReligiousContract(FutureContracts.ReligiousActivityContract contract) {
        if (contract != null) religiousContracts.add(contract);
    }

    @Override
    public void registerWorkshopContract(FutureContracts.WorkshopMentorshipContract contract) {
        if (contract != null) workshopContracts.add(contract);
    }

    @Override
    public void registerChronicleContract(FutureContracts.ChroniclePublisherContract contract) {
        if (contract != null) chronicleContracts.add(contract);
    }

    @Override
    public void registerSkillContract(FutureContracts.SkillRecreationContract contract) {
        if (contract != null) skillContracts.add(contract);
    }

    @Override
    public int activeActivityCount(MinecraftServer server) {
        return server == null ? 0 : activities.activeInstances(server).size();
    }

    @Override
    public boolean isEntityInActivity(UUID entityId) {
        return entityId != null && activities.isEntityInActivity(entityId);
    }

    public List<McaActivitiesApi.EligibilityPredicate> eligibilityPredicates() { return eligibilityPredicates; }
    public List<McaActivitiesApi.SocialConsequenceHandler> consequenceHandlers() { return consequenceHandlers; }
    public List<McaActivitiesApi.MemorySink> memorySinks() { return memorySinks; }
    public List<McaActivitiesApi.ExternalScheduleProvider> scheduleProviders() { return scheduleProviders; }
    public List<FutureContracts.FestivalContract> festivalContracts() { return festivalContracts; }
    public List<FutureContracts.GuildCommerceContract> guildContracts() { return guildContracts; }
    public List<FutureContracts.ReligiousActivityContract> religiousContracts() { return religiousContracts; }
    public List<FutureContracts.WorkshopMentorshipContract> workshopContracts() { return workshopContracts; }
    public List<FutureContracts.ChroniclePublisherContract> chronicleContracts() { return chronicleContracts; }
    public List<FutureContracts.SkillRecreationContract> skillContracts() { return skillContracts; }
}
