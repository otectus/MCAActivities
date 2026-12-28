package dev.otectus.mcaactivities.invitation;

import dev.otectus.mcaactivities.activity.ActivityRegistryImpl;
import dev.otectus.mcaactivities.activity.ActivityServices;
import dev.otectus.mcaactivities.ai.ActivityNpcController;
import dev.otectus.mcaactivities.api.McaActivitiesApi;
import dev.otectus.mcaactivities.compat.CanonicalActorIds;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.InvitationEvaluator;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import dev.otectus.mcaactivities.core.lifecycle.InvitationState;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.core.lifecycle.TimeOfDayWindow;
import dev.otectus.mcaactivities.core.lifecycle.WeatherRequirement;
import dev.otectus.mcaactivities.location.LocationDiscoveryService;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import dev.otectus.mcaactivities.preference.PreferenceManager;
import dev.otectus.mcaactivities.registry.ModSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Authoritative owner for player-initiated and NPC-initiated social invitations.
 */
public final class InvitationManager {
    private static volatile TagKey<Item> fishingEquipmentTag;

    private final ActivityRegistryImpl registry;
    private final LocationDiscoveryService locations;
    private final PreferenceManager preferences;
    private final List<McaActivitiesApi.InvitationProvider> externalProviders = new CopyOnWriteArrayList<>();
    private final Random rng = new Random();
    private ActivityServices.EcosystemView ecosystem;
    private ActivityServices.ConsequenceSink consequences;

    public InvitationManager(ActivityRegistryImpl registry,
                             LocationDiscoveryService locations,
                             PreferenceManager preferences) {
        this.registry = registry;
        this.locations = locations;
        this.preferences = preferences;
    }

    public void setHooks(ActivityServices.EcosystemView ecosystem, ActivityServices.ConsequenceSink consequences) {
        this.ecosystem = ecosystem;
        this.consequences = consequences;
    }

    public List<InvitationRecord> openInvitationsFor(net.minecraft.server.MinecraftServer server, UUID playerId) {
        if (server == null || playerId == null) return List.of();
        ActivitiesSavedData data = ActivitiesSavedData.get(server);
        List<InvitationRecord> out = new ArrayList<>();
        for (InvitationRecord r : data.invitations().values()) {
            if (r.getState().isOpen() && r.getInvitedIds().contains(playerId)) {
                out.add(r);
            }
        }
        return out;
    }

    public void registerProvider(McaActivitiesApi.InvitationProvider provider) {
        if (provider != null) externalProviders.add(provider);
    }

    public InvitationEvaluator.EvaluationContext buildEvaluationContext(ServerLevel level,
                                                                        LivingEntity npc,
                                                                        ServerPlayer player,
                                                                        ActivityDefinitionSpec spec,
                                                                        boolean hasLocation,
                                                                        boolean npcAlreadyActive) {
        long dayTime = level.getDayTime();
        long tick = level.getGameTime();
        NpcPreferenceProfile profile = preferences.getOrCreate(level, npc);
        String age = McaCompat.getAgeGroup(npc);
        int hearts = player == null ? 0 : McaCompat.getHearts(npc, player);
        boolean family = player != null && McaCompat.areFamily(level, npc.getUUID(), player.getUUID());
        boolean romantic = player != null && McaCompat.isRomanticOrSpouse(npc, player);
        boolean danger = npc.hurtTime > 0
                || McaCompat.isPanickingOrGrieving(npc)
                || !level.getEntitiesOfClass(Monster.class, new AABB(npc.blockPosition()).inflate(8.0)).isEmpty()
                || (ecosystem != null && ecosystem.isInDangerOrRestrained(level, npc.getUUID()));
        boolean sleeping = npc.isSleeping() || (dayTime % 24000L >= 13500L && dayTime % 24000L <= 23000L && !spec.preferredTimes().contains(TimeOfDayWindow.NIGHT));
        boolean working = McaCompat.hasChoreOrFollowOrStay(npc)
                || (ecosystem != null && ecosystem.isBusyInExternalSystem(level, npc));
        boolean inConv = McaCompat.isInteractingWithAnyPlayer(npc)
                || (ecosystem != null && ecosystem.isInActiveConversation(npc.getUUID()));
        boolean restrainedOrHostile = McaCompat.isHostileMobCompatProxy(npc)
                || ActivityNpcController.isPreemptedByHigherPriorityLease(npc)
                || (ecosystem != null && !ecosystem.maySocialize(npc, player));

        boolean hasEquip = player == null || hasRequiredEquipment(npc, player, spec);
        boolean sheltered = !level.canSeeSky(npc.blockPosition().above());
        boolean weatherOk = spec.weatherRequirement().matches(level.isRaining(), level.isThundering(), sheltered);

        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        UUID canonicalNpcId = CanonicalActorIds.of(npc);
        boolean cooldown = player != null
                && (data.pairCooldowns().getOrDefault(pairKey(canonicalNpcId, player.getUUID()) + ":" + spec.id(), 0L) > tick
                || (!canonicalNpcId.equals(npc.getUUID())
                && data.pairCooldowns().getOrDefault(pairKey(npc.getUUID(), player.getUUID()) + ":" + spec.id(), 0L) > tick));

        return new InvitationEvaluator.EvaluationContext(
                age, hearts, family, romantic, danger, working, sleeping,
                npcAlreadyActive, inConv, restrainedOrHostile,
                hasEquip, hasLocation, weatherOk, cooldown, dayTime, profile);
    }

    public InvitationEvaluator.EvaluationResult evaluatePlayerInvite(ServerLevel level, ServerPlayer player,
                                                                     LivingEntity npc, ActivityDefinitionSpec spec,
                                                                     boolean usePlayerLoc, boolean npcAlreadyActive) {
        BlockPos searchCenter = usePlayerLoc ? player.blockPosition() : npc.blockPosition();
        Optional<LocationAnchorSnapshot> locOpt = usePlayerLoc
                ? Optional.of(new LocationAnchorSnapshot(
                        level.dimension().location().toString(),
                        player.blockPosition().getX(), player.blockPosition().getY(), player.blockPosition().getZ(),
                        "player_proposed", "player", locations.findNearbySeats(level, player.blockPosition(), 3),
                        "Right Here", ""))
                : locations.findBestLocation(level, searchCenter, spec.preferredLocationTypes(), 0);

        InvitationEvaluator.EvaluationContext ctx = buildEvaluationContext(
                level, npc, player, spec, locOpt.isPresent(), npcAlreadyActive);
        return InvitationEvaluator.evaluate(spec, ctx, registry.all());
    }

    public InvitationRecord createScheduledOrAcceptedInvitation(ServerLevel level, UUID senderId, boolean senderIsNpc,
                                                                String senderName, List<UUID> invitedIds,
                                                                String activityId, LocationAnchorSnapshot loc,
                                                                long delayTicks, boolean autoAcceptSender) {
        long now = level.getGameTime();
        boolean immediate = delayTicks <= 0L;
        long scheduled = now + Math.max(0L, delayTicks);
        long expires = scheduled + 12000L; // 10 minutes grace window

        InvitationRecord inv = new InvitationRecord(
                UUID.randomUUID(), activityId, senderId, senderIsNpc, senderName,
                now, scheduled, expires, immediate);
        inv.getInvitedIds().addAll(invitedIds);
        if (autoAcceptSender) inv.getAcceptedIds().add(senderId);
        inv.setProposedLocation(loc);

        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        data.invitations().put(inv.getInvitationId(), inv);
        data.setDirty();
        if (consequences != null) consequences.onInvitationIssued(level, inv);
        return inv;
    }

    public boolean acceptInvitation(ServerLevel level, UUID invitationId, UUID responderId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        InvitationRecord inv = data.invitations().get(invitationId);
        if (inv == null || !inv.getState().isOpen() || responderId == null || !inv.getInvitedIds().contains(responderId)) {
            return false;
        }
        inv.getAcceptedIds().add(responderId);
        inv.setState(InvitationState.ACCEPTED);
        data.setDirty();
        if (consequences != null) consequences.onInvitationAccepted(level, inv, responderId);
        return true;
    }

    public boolean declineInvitation(ServerLevel level, UUID invitationId, UUID responderId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        InvitationRecord inv = data.invitations().get(invitationId);
        if (inv == null || !inv.getState().isOpen() || responderId == null || !inv.getInvitedIds().contains(responderId)) {
            return false;
        }
        inv.getDeclinedIds().add(responderId);
        inv.setState(InvitationState.DECLINED);
        data.setDirty();
        // Declining casual recreation NEVER harms friendship!
        if (consequences != null) consequences.onInvitationDeclined(level, inv, responderId, "reason.mcaactivities.low_interest");
        return true;
    }

    public boolean postponeInvitation(ServerLevel level, UUID invitationId, long extraDelayTicks) {
        return postponeInvitation(level, invitationId, null, extraDelayTicks);
    }

    public boolean postponeInvitation(ServerLevel level, UUID invitationId, UUID actorId, long extraDelayTicks) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        InvitationRecord inv = data.invitations().get(invitationId);
        if (inv == null || !inv.getState().isOpen()) return false;
        if (actorId != null && !inv.getSenderId().equals(actorId) && !inv.getInvitedIds().contains(actorId)) {
            return false;
        }
        long now = level.getGameTime();
        long delay = Math.max(200L, Math.min(24000L, extraDelayTicks));
        inv.setScheduledTick(now + delay);
        inv.setExpiresTick(now + delay + 12000L);
        inv.setImmediate(false);
        inv.setReminderSent(false);
        inv.setState(InvitationState.POSTPONED);
        data.setDirty();
        return true;
    }

    public boolean cancelInvitation(ServerLevel level, UUID invitationId) {
        return cancelInvitation(level, invitationId, null);
    }

    public boolean cancelInvitation(ServerLevel level, UUID invitationId, UUID actorId) {
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        InvitationRecord inv = data.invitations().get(invitationId);
        if (inv == null) return false;
        if (actorId != null && !inv.getSenderId().equals(actorId) && !inv.getInvitedIds().contains(actorId)) {
            return false;
        }
        inv.setState(InvitationState.CANCELED);
        data.setDirty();
        return true;
    }

    public void tickNpcInitiatedInvitations(ServerLevel level,
                                            java.util.function.Predicate<UUID> isEntityBusyInActivity,
                                            List<ActivityInstanceState> currentActivities) {
        if (!ActivitiesConfig.COMMON.enableNpcInitiatedInvitations.get()) return;
        long now = level.getGameTime();
        long interval = ActivitiesConfig.COMMON.npcInvitationIntervalTicks.get();
        if (now % interval != 0L) return;

        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        for (ServerPlayer player : level.players()) {
            if (!isSafePlayerForInvite(level, player, isEntityBusyInActivity)) continue;

            // Skip if player already has >= 3 pending NPC invitations
            long pendingForPlayer = data.invitations().values().stream()
                    .filter(inv -> inv.isSenderIsNpc() && inv.getState() == InvitationState.PENDING
                            && inv.getInvitedIds().contains(player.getUUID()))
                    .count();
            if (pendingForPlayer >= 3) continue;

            List<LivingEntity> nearby = McaCompat.getNearbyVillageResidents(level, player.blockPosition(), 28.0);
            for (LivingEntity npc : nearby) {
                if (isEntityBusyInActivity.test(npc.getUUID())) continue;
                if (!npc.isAlive() || npc.isSleeping() || npc.hurtTime > 0) continue;
                if (McaCompat.isPanickingOrGrieving(npc) || McaCompat.hasChoreOrFollowOrStay(npc)
                        || McaCompat.isInteractingWithAnyPlayer(npc)
                        || ActivityNpcController.isPreemptedByHigherPriorityLease(npc)) continue;
                if (ecosystem != null && (ecosystem.isInDangerOrRestrained(level, npc.getUUID())
                        || ecosystem.isBusyInExternalSystem(level, npc)
                        || ecosystem.isInActiveConversation(npc.getUUID())
                        || !ecosystem.maySocialize(npc, player))) continue;
                if (data.npcInviteCooldowns().getOrDefault(npc.getUUID(), 0L) > now) continue;
                int hearts = McaCompat.getHearts(npc, player);
                if (hearts < 15 && !McaCompat.areFamily(level, npc.getUUID(), player.getUUID())) continue;

                Optional<ActivityDefinitionSpec> chosen = pickActivityForNpcToPropose(level, npc, player);
                if (chosen.isEmpty()) continue;

                ActivityDefinitionSpec spec = chosen.get();
                Optional<LocationAnchorSnapshot> loc = locations.findBestLocation(
                        level, npc.blockPosition(), spec.preferredLocationTypes(), 0);
                if (loc.isEmpty()) continue;

                InvitationRecord inv = createScheduledOrAcceptedInvitation(
                        level, npc.getUUID(), true, npc.getDisplayName().getString(),
                        List.of(player.getUUID()), spec.id(), loc.get(), 400L, true);

                data.npcInviteCooldowns().put(npc.getUUID(),
                        now + ActivitiesConfig.COMMON.npcInvitationCooldownTicks.get());
                data.setDirty();

                player.sendSystemMessage(Component.translatable("msg.mcaactivities.invite_received",
                        npc.getDisplayName(), Component.translatable(spec.titleKey()), loc.get().displayName()));
                level.playSound(null, player.blockPosition(), ModSounds.INVITATION_CHIME.get(),
                        SoundSource.PLAYERS, 0.5f, 1.0f);
                break; // At most 1 NPC invite per player per interval
            }
        }
    }

    private Optional<ActivityDefinitionSpec> pickActivityForNpcToPropose(ServerLevel level, LivingEntity npc, ServerPlayer player) {
        // Consult external invitation providers first
        for (McaActivitiesApi.InvitationProvider p : externalProviders) {
            try {
                Optional<String> ext = p.proposeInvitationActivity(level, npc, player);
                if (ext.isPresent()) {
                    Optional<ActivityDefinitionSpec> s = registry.get(ext.get());
                    if (s.isPresent() && s.get().enabled()) return s;
                }
            } catch (Throwable ignored) {
            }
        }
        NpcPreferenceProfile profile = preferences.getOrCreate(level, npc);
        List<ActivityDefinitionSpec> candidates = new ArrayList<>();
        for (ActivityDefinitionSpec spec : registry.all()) {
            if (!spec.enabled()) continue;
            if (!spec.ageEligibility().isEligible(McaCompat.getAgeGroup(npc))) continue;
            boolean family = McaCompat.areFamily(level, npc.getUUID(), player.getUUID());
            boolean romantic = McaCompat.isRomanticOrSpouse(npc, player);
            if (!spec.relationshipRequirement().satisfies(McaCompat.getHearts(npc, player), family, romantic)) continue;
            if (!spec.isPreferredTime(level.getDayTime())) continue;
            boolean sheltered = !level.canSeeSky(npc.blockPosition().above());
            if (!spec.weatherRequirement().matches(level.isRaining(), level.isThundering(), sheltered)) continue;
            if (profile.scoreActivity(spec) >= 0.45) {
                candidates.add(spec);
            }
        }
        if (candidates.isEmpty()) return Optional.empty();
        return Optional.of(candidates.get(rng.nextInt(candidates.size())));
    }

    private boolean isSafePlayerForInvite(ServerLevel level, ServerPlayer player,
                                          java.util.function.Predicate<UUID> busyCheck) {
        if (!player.isAlive() || player.isSpectator() || player.containerMenu != player.inventoryMenu) {
            return false;
        }
        if (player.hurtTime > 0 || busyCheck.test(player.getUUID())) {
            return false;
        }
        if (ecosystem != null && (ecosystem.isInActiveConversation(player.getUUID())
                || ecosystem.isInDangerOrRestrained(level, player.getUUID()))) {
            return false;
        }
        return level.getEntitiesOfClass(Monster.class, new AABB(player.blockPosition()).inflate(10.0),
                m -> m.isAlive() && m.getTarget() == player).isEmpty();
    }

    public static TagKey<Item> fishingEquipmentTag() {
        TagKey<Item> tag = fishingEquipmentTag;
        if (tag == null) {
            tag = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("mcaactivities", "fishing_equipment"));
            fishingEquipmentTag = tag;
        }
        return tag;
    }

    public static boolean isFishingEquipment(ItemStack stack) {
        return isFishingEquipment(stack, fishingEquipmentTag());
    }

    public static boolean isFishingEquipment(ItemStack stack, TagKey<Item> tag) {
        if (stack == null || stack.isEmpty()) return false;
        if (stack.getItem() instanceof FishingRodItem) return true;
        return tag != null && stack.is(tag);
    }

    public static boolean hasRequiredEquipment(LivingEntity npc, ServerPlayer player, ActivityDefinitionSpec spec) {
        if (spec.requiredEquipmentTags().isEmpty()) return true;
        for (String tagStr : spec.requiredEquipmentTags()) {
            // Meals can be shared if either the player or NPC carries food (or at tavern/picnic where optional).
            if (tagStr.endsWith("meal_foods")) {
                TagKey<Item> tag = TagKey.create(Registries.ITEM, ResourceLocation.parse(tagStr));
                boolean playerHas = player != null && (player.getMainHandItem().is(tag) || player.getOffhandItem().is(tag)
                        || player.getInventory().items.stream().anyMatch(s -> !s.isEmpty() && (s.is(tag) || s.has(net.minecraft.core.component.DataComponents.FOOD))));
                if (playerHas) {
                    continue;
                }
                // Informal tavern/dining or NPC host can still gather without requiring player to hold food upfront,
                // while continuing to enforce any remaining required equipment tags (MA-022).
                continue;
            }
            if (tagStr.endsWith("fishing_equipment")) {
                ResourceLocation rl = ResourceLocation.tryParse(tagStr);
                TagKey<Item> tag = rl != null ? TagKey.create(Registries.ITEM, rl) : fishingEquipmentTag();
                boolean playerRod = player != null && (isFishingEquipment(player.getMainHandItem(), tag)
                        || isFishingEquipment(player.getOffhandItem(), tag)
                        || player.getInventory().items.stream().anyMatch(s -> isFishingEquipment(s, tag)));
                boolean npcRod = npc != null && (isFishingEquipment(npc.getMainHandItem(), tag)
                        || isFishingEquipment(npc.getOffhandItem(), tag));
                if (!playerRod && !npcRod) return false;
            } else {
                ResourceLocation rl = ResourceLocation.tryParse(tagStr);
                if (rl != null) {
                    TagKey<Item> tag = TagKey.create(Registries.ITEM, rl);
                    boolean playerHas = player != null && (player.getMainHandItem().is(tag)
                            || player.getOffhandItem().is(tag)
                            || player.getInventory().items.stream().anyMatch(s -> !s.isEmpty() && s.is(tag)));
                    boolean npcHas = npc != null && npc.getMainHandItem().is(tag);
                    if (!playerHas && !npcHas) return false;
                }
            }
        }
        return true;
    }

    public static String pairKey(UUID a, UUID b) {
        return a.compareTo(b) <= 0 ? (a + ":" + b) : (b + ":" + a);
    }

    public void tickExpirationsAndReminders(ServerLevel level) {
        long now = level.getGameTime();
        ActivitiesSavedData data = ActivitiesSavedData.get(level.getServer());
        List<UUID> expired = new ArrayList<>();
        for (InvitationRecord inv : data.invitations().values()) {
            if (!inv.getState().isOpen()) continue;
            if (now >= inv.getExpiresTick()) {
                inv.setState(InvitationState.EXPIRED);
                expired.add(inv.getInvitationId());
                continue;
            }
            if ((inv.getState() == InvitationState.ACCEPTED || inv.getState() == InvitationState.POSTPONED)
                    && !inv.isReminderSent()
                    && inv.getScheduledTick() > now
                    && inv.getScheduledTick() - now <= 200L) {
                inv.setReminderSent(true);
                for (UUID target : inv.getInvitedIds()) {
                    ServerPlayer sp = level.getServer().getPlayerList().getPlayer(target);
                    if (sp != null) {
                        registry.get(inv.getActivityId()).ifPresent(spec ->
                                sp.sendSystemMessage(Component.translatable("msg.mcaactivities.invite_received",
                                        inv.getSenderName(), Component.translatable(spec.titleKey()),
                                        inv.getProposedLocation() != null ? inv.getProposedLocation().displayName() : "Nearby")));
                    }
                }
                data.setDirty();
            }
        }
        if (!expired.isEmpty()) {
            for (UUID id : expired) data.invitations().remove(id);
            data.setDirty();
        }
    }
}
