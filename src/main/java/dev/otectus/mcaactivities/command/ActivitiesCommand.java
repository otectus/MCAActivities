package dev.otectus.mcaactivities.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.otectus.mcaactivities.ActivitiesRuntime;
import dev.otectus.mcaactivities.compat.IntegrationStatusRegistry;
import dev.otectus.mcaactivities.compat.mca.McaCompat;
import dev.otectus.mcaactivities.config.ActivitiesConfig;
import dev.otectus.mcaactivities.core.lifecycle.ActivityDefinitionSpec;
import dev.otectus.mcaactivities.core.lifecycle.ActivityInstanceState;
import dev.otectus.mcaactivities.core.lifecycle.InvitationEvaluator;
import dev.otectus.mcaactivities.core.lifecycle.InvitationRecord;
import dev.otectus.mcaactivities.core.lifecycle.LocationAnchorSnapshot;
import dev.otectus.mcaactivities.core.lifecycle.NpcPreferenceProfile;
import dev.otectus.mcaactivities.persistence.ActivitiesSavedData;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Full §31 `/activities` administrative and diagnostic command hierarchy.
 * Separates read-only inspection subcommands from permission-gated state modifications.
 */
public final class ActivitiesCommand {
    private ActivitiesCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher, ActivitiesRuntime rt) {
        dispatcher.register(Commands.literal("activities")
                .then(Commands.literal("list").executes(ctx -> listActivities(ctx.getSource(), rt)))
                .then(Commands.literal("active").executes(ctx -> listActive(ctx.getSource(), rt)))
                .then(Commands.literal("scheduled").executes(ctx -> listScheduled(ctx.getSource(), rt)))
                .then(Commands.literal("games").executes(ctx -> listGames(ctx.getSource(), rt)))
                .then(Commands.literal("integrations").executes(ctx -> listIntegrations(ctx.getSource(), rt)))
                .then(Commands.literal("queues").executes(ctx -> showQueues(ctx.getSource(), rt)))
                .then(Commands.literal("stats").executes(ctx -> showStats(ctx.getSource(), rt)))
                .then(Commands.literal("export").requires(s -> s.hasPermission(2))
                        .executes(ctx -> exportDiagnostics(ctx.getSource(), rt)))
                .then(Commands.literal("locations")
                        .executes(ctx -> inspectLocations(ctx.getSource(), rt, ActivitiesConfig.COMMON.activitySearchRadius.get()))
                        .then(Commands.argument("radius", IntegerArgumentType.integer(8, 128))
                                .executes(ctx -> inspectLocations(ctx.getSource(), rt, IntegerArgumentType.getInteger(ctx, "radius")))))
                .then(Commands.literal("preferences")
                        .then(Commands.argument("npc", EntityArgument.entity())
                                .executes(ctx -> inspectPreferences(ctx.getSource(), rt, EntityArgument.getEntity(ctx, "npc")))))
                .then(Commands.literal("eligibility")
                        .then(Commands.argument("npc", EntityArgument.entity())
                                .then(Commands.argument("activity", ResourceLocationArgument.id())
                                        .executes(ctx -> diagnoseEligibility(ctx.getSource(), rt,
                                                EntityArgument.getEntity(ctx, "npc"),
                                                ResourceLocationArgument.getId(ctx, "activity"))))))
                .then(Commands.literal("diagnose")
                        .then(Commands.argument("npc", EntityArgument.entity())
                                .then(Commands.argument("activity", ResourceLocationArgument.id())
                                        .executes(ctx -> diagnoseEligibility(ctx.getSource(), rt,
                                                EntityArgument.getEntity(ctx, "npc"),
                                                ResourceLocationArgument.getId(ctx, "activity"))))))
                .then(Commands.literal("autonomy")
                        .then(Commands.literal("explain")
                                .then(Commands.argument("npc", EntityArgument.entity())
                                        .executes(ctx -> explainAutonomy(ctx.getSource(), rt, EntityArgument.getEntity(ctx, "npc"))))))
                .then(Commands.literal("ai")
                        .then(Commands.literal("status").executes(ctx -> showAiStatus(ctx.getSource(), rt)))
                        .then(Commands.literal("diagnose")
                                .then(Commands.argument("npc", EntityArgument.entity())
                                        .executes(ctx -> diagnoseNpcAi(ctx.getSource(), rt, EntityArgument.getEntity(ctx, "npc"))))))
                .then(Commands.literal("settlement")
                        .then(Commands.literal("status").executes(ctx -> showSettlementStatus(ctx.getSource(), rt))))
                .then(Commands.literal("logistics")
                        .then(Commands.literal("status").executes(ctx -> showLogisticsStatus(ctx.getSource(), rt)))
                        .then(Commands.literal("classify").executes(ctx -> classifyHeldItem(ctx.getSource(), rt))))
                .then(Commands.literal("stop").requires(s -> s.hasPermission(2))
                        .then(Commands.argument("target", StringArgumentType.word())
                                .executes(ctx -> stopActivity(ctx.getSource(), rt, StringArgumentType.getString(ctx, "target")))))
                .then(Commands.literal("recover").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("all").executes(ctx -> recoverAll(ctx.getSource(), rt)))
                        .then(Commands.literal("match")
                                .then(Commands.argument("matchId", StringArgumentType.word())
                                        .executes(ctx -> recoverMatch(ctx.getSource(), rt, StringArgumentType.getString(ctx, "matchId")))))
                        .then(Commands.literal("board")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .executes(ctx -> recoverBoard(ctx.getSource(), rt, BlockPosArgument.getLoadedBlockPos(ctx, "pos")))))
                        .then(Commands.argument("target", EntityArgument.entity())
                                .executes(ctx -> recoverEntity(ctx.getSource(), rt, EntityArgument.getEntity(ctx, "target")))))
                .then(Commands.literal("reload").requires(s -> s.hasPermission(2))
                        .executes(ctx -> {
                            rt.locations().invalidateCache();
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "[MCA: Activities] Cleared location cache; run /reload to reload JSON datapacks."), true);
                            return 1;
                        }))
                .then(Commands.literal("dev").requires(s -> s.hasPermission(2))
                        .then(Commands.literal("start")
                                .then(Commands.argument("activity", ResourceLocationArgument.id())
                                        .then(Commands.argument("npc", EntityArgument.entity())
                                                .executes(ctx -> devStart(ctx.getSource(), rt,
                                                        ResourceLocationArgument.getId(ctx, "activity"),
                                                        EntityArgument.getEntity(ctx, "npc"), null))
                                                .then(Commands.argument("opponent", EntityArgument.entity())
                                                        .executes(ctx -> devStart(ctx.getSource(), rt,
                                                                ResourceLocationArgument.getId(ctx, "activity"),
                                                                EntityArgument.getEntity(ctx, "npc"),
                                                                EntityArgument.getEntity(ctx, "opponent")))))))));
    }

    private static int listActivities(CommandSourceStack src, ActivitiesRuntime rt) {
        List<ActivityDefinitionSpec> all = rt.registry().all();
        src.sendSuccess(() -> Component.literal("Registered activities (" + all.size() + "):"), false);
        for (ActivityDefinitionSpec s : all) {
            src.sendSuccess(() -> Component.literal(" - " + s.id() + " [" + (s.enabled() ? "enabled" : "disabled")
                    + ", cap=" + s.minParticipants() + ".." + s.maxParticipants() + "]"), false);
        }
        return all.size();
    }

    private static int listActive(CommandSourceStack src, ActivitiesRuntime rt) {
        var list = rt.activityManager().activeInstances(src.getServer());
        src.sendSuccess(() -> Component.literal("Active activities (" + list.size() + "):"), false);
        for (ActivityInstanceState a : list) {
            String loc = a.getLocation() != null ? a.getLocation().displayName() : "none";
            long activeTicks = a.getStartedTick() >= 0L ? Math.max(0L, src.getLevel().getGameTime() - a.getStartedTick()) : 0L;
            src.sendSuccess(() -> Component.literal(" - " + a.getInstanceId() + " " + a.getDefinitionId()
                    + " state=" + a.getLifecycleState() + " participants=" + a.getParticipants().size()
                    + " ticks=" + activeTicks + " @" + loc), false);
        }
        return list.size();
    }

    private static int listScheduled(CommandSourceStack src, ActivitiesRuntime rt) {
        ActivitiesSavedData data = ActivitiesSavedData.get(src.getServer());
        int count = 0;
        for (InvitationRecord inv : data.invitations().values()) {
            count++;
            src.sendSuccess(() -> Component.literal(" - inv=" + inv.getInvitationId() + " " + inv.getActivityId()
                    + " state=" + inv.getState() + " from=" + inv.getSenderName()
                    + " schedTick=" + inv.getScheduledTick()), false);
        }
        int finalCount = count;
        src.sendSuccess(() -> Component.literal("Total open/scheduled invitations: " + finalCount), false);
        return count;
    }

    private static int listGames(CommandSourceStack src, ActivitiesRuntime rt) {
        ActivitiesSavedData data = ActivitiesSavedData.get(src.getServer());
        int active = 0;
        for (var c : data.chessMatches().values()) {
            if (!c.getStatus().isTerminal()) active++;
            var meta = data.matchMeta().get(c.getMatchId());
            var res = rt.tabletopGames().reservations().getByMatch(c.getMatchId()).orElse(null);
            src.sendSuccess(() -> Component.literal(" - Chess " + c.getMatchId() + " " + c.getWhiteName() + " vs "
                    + c.getBlackName() + " status=" + c.getStatus() + " rev=" + c.getRevision()
                    + (res != null ? " @" + res.boardKey().compactLabel() + " gen=" + res.generation() : "")
                    + (meta != null && meta.clockPaired ? " clock=" + (meta.whiteClockMs / 1000) + "s/" + (meta.blackClockMs / 1000) + "s" : "")
                    + (meta != null && meta.paused ? " [PAUSED]" : "")), false);
        }
        for (var d : data.diceMatches().values()) {
            if (!d.getStatus().isTerminal()) active++;
            src.sendSuccess(() -> Component.literal(" - Dice " + d.getMatchId() + " round=" + d.getCurrentRound()
                    + " status=" + d.getStatus() + " rev=" + d.getRevision()), false);
        }
        for (var c4 : data.connectFourMatches().values()) {
            if (!c4.getStatus().isTerminal()) active++;
            var res = rt.tabletopGames().reservations().getByMatch(c4.getMatchId()).orElse(null);
            src.sendSuccess(() -> Component.literal(" - ConnectFour " + c4.getMatchId() + " " + c4.getPlayerOneName()
                    + " vs " + c4.getPlayerTwoName() + " status=" + c4.getStatus() + " rev=" + c4.getRevision()
                    + " pieces=" + c4.getTotalPieces()
                    + (res != null ? " @" + res.boardKey().compactLabel() + " gen=" + res.generation() : "")), false);
        }
        for (var ttt : data.ticTacToeMatches().values()) {
            if (!ttt.getStatus().isTerminal()) active++;
            var res = rt.tabletopGames().reservations().getByMatch(ttt.getMatchId()).orElse(null);
            src.sendSuccess(() -> Component.literal(" - TicTacToe " + ttt.getMatchId() + " " + ttt.getPlayerOneName()
                    + " vs " + ttt.getPlayerTwoName() + " status=" + ttt.getStatus() + " rev=" + ttt.getRevision()
                    + " moves=" + ttt.getMoveCount()
                    + (res != null ? " @" + res.boardKey().compactLabel() + " gen=" + res.generation() : "")), false);
        }
        int fActive = active;
        var w = rt.tabletopGames().aiWorker().diagnostics();
        src.sendSuccess(() -> Component.literal("Active matches: " + fActive
                + ", reserved boards: " + rt.tabletopGames().reservations().allReservations().size()
                + ", history: " + data.matchHistory().snapshot().size()
                + ", lastMismatch=" + rt.tabletopGames().lastMismatchSummary()
                + ", aiWorker=[active=" + w.activeCount() + "/" + w.workerThreads()
                + " q=" + w.queueSize() + "/" + w.queueCapacity()
                + " last=" + w.lastElapsedMs() + "ms d=" + w.lastDepth() + " n=" + w.lastNodes()
                + " cancel=" + w.cancelledCount() + "]"), false);
        return Math.max(1, fActive);
    }

    private static int listIntegrations(CommandSourceStack src, ActivitiesRuntime rt) {
        rt.ensureIntegrationsInitialized();
        Map<String, IntegrationStatusRegistry.Entry> all = rt.integrationStatuses().all();
        src.sendSuccess(() -> Component.literal("MCA: Activities Integrations (" + all.size() + "):"), false);
        for (var e : all.values()) {
            src.sendSuccess(() -> Component.literal(" - " + e.displayName() + " [" + e.modId() + "]: "
                    + e.status() + (e.detail().isBlank() ? "" : " (" + e.detail() + ")")), false);
        }
        var appliedMixins = dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry.appliedMixins();
        var failedMixins = dev.otectus.mcaactivities.compat.tabletopcraft.TtcGuardRegistry.failedMixins();
        src.sendSuccess(() -> Component.literal("Table Top Craft detail: " + rt.ttcBridge().diagnosticSummary()
                + " | mixins=" + appliedMixins.size() + "/9 active"
                + " | applied=" + appliedMixins
                + " | failed=" + failedMixins), false);
        return all.size();
    }

    private static int showQueues(CommandSourceStack src, ActivitiesRuntime rt) {
        var q = rt.activityManager().getWorkQueue();
        var w = rt.tabletopGames().aiWorker().diagnostics();
        src.sendSuccess(() -> Component.literal("Work queue: pending=" + q.size()
                + ", processed=" + q.getProcessedCount() + ", dropped=" + q.getDroppedCount()
                + ", activeInstances=" + rt.activityManager().activeInstances(src.getServer()).size()
                + " | AI worker: active=" + w.activeCount() + "/" + w.workerThreads()
                + ", queued=" + w.queueSize() + "/" + w.queueCapacity()
                + ", done=" + w.completedCount() + ", cancelled=" + w.cancelledCount()
                + ", rejected=" + w.rejectedCount() + ", failed=" + w.failedCount()), false);
        return 1;
    }

    private static int showStats(CommandSourceStack src, ActivitiesRuntime rt) {
        Map<String, String> snap = rt.metrics().snapshotMap();
        var w = rt.tabletopGames().aiWorker().diagnostics();
        src.sendSuccess(() -> Component.literal("Performance metrics: " + snap
                + " | aiLastDepth=" + w.lastDepth() + " aiLastMs=" + w.lastElapsedMs()
                + " aiLastNodes=" + w.lastNodes()
                + " reservedBoards=" + rt.tabletopGames().reservations().allReservations().size()), false);
        return 1;
    }

    private static int exportDiagnostics(CommandSourceStack src, ActivitiesRuntime rt) {
        ActivitiesSavedData data = ActivitiesSavedData.get(src.getServer());
        var w = rt.tabletopGames().aiWorker().diagnostics();
        String summary = "MCA: Activities v" + net.minecraftforge.fml.ModList.get().getModContainerById("mcaactivities")
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("?")
                + " Export | schema=" + ActivitiesSavedData.SCHEMA_VERSION
                + " active=" + rt.activityManager().activeInstances(src.getServer()).size()
                + " prefs=" + data.preferences().size()
                + " gameProfiles=" + data.npcGameProfiles().size()
                + " invites=" + data.invitations().size()
                + " markers=" + data.markers().size()
                + " chess=" + data.chessMatches().size()
                + " connectFour=" + data.connectFourMatches().size()
                + " ticTacToe=" + data.ticTacToeMatches().size()
                + " dice=" + data.diceMatches().size()
                + " reserved=" + rt.tabletopGames().reservations().allReservations().size()
                + " ttc=(" + rt.ttcBridge().diagnosticSummary() + ")"
                + " aiWorker=(done=" + w.completedCount() + ",cancel=" + w.cancelledCount() + ",lastMs=" + w.lastElapsedMs() + ")"
                + " lastMismatch=" + rt.tabletopGames().lastMismatchSummary()
                + " loadDiag=" + data.loadDiagnostics().size()
                + " metrics=" + rt.metrics().snapshotMap();
        src.sendSuccess(() -> Component.literal(summary), false);
        return 1;
    }

    private static int inspectLocations(CommandSourceStack src, ActivitiesRuntime rt, int radius) {
        BlockPos pos = BlockPos.containing(src.getPosition());
        List<LocationAnchorSnapshot> found = rt.locations().discoverLocations(
                src.getLevel(), pos, java.util.List.of(), radius);
        src.sendSuccess(() -> Component.literal("Discovered locations within " + radius + " blocks (" + found.size() + "):"), false);
        for (int i = 0; i < Math.min(12, found.size()); i++) {
            LocationAnchorSnapshot loc = found.get(i);
            src.sendSuccess(() -> Component.literal(" - " + loc.locationType() + " '" + loc.displayName() + "' @ "
                    + loc.x() + "," + loc.y() + "," + loc.z() + " (src=" + loc.blockKind()
                    + ", seats=" + loc.seatCoords().size() + ")"), false);
        }
        return found.size();
    }

    private static int inspectPreferences(CommandSourceStack src, ActivitiesRuntime rt, Entity ent) {
        if (!(ent instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)) {
            src.sendFailure(Component.literal("Target entity is not an eligible MCA villager."));
            return 0;
        }
        NpcPreferenceProfile prof = rt.preferences().getOrCreate(src.getLevel(), npc);
        src.sendSuccess(() -> Component.literal("Preferences for " + npc.getDisplayName().getString()
                + " [" + McaCompat.getPersonalityName(npc) + ", " + McaCompat.getProfessionId(npc) + "]: "
                + "groupSize=" + prof.getPreferredGroupSize()
                + ", baseline=" + prof.getBaselineView()
                + ", drift=" + prof.getDriftView()), false);
        return 1;
    }

    private static int diagnoseEligibility(CommandSourceStack src, ActivitiesRuntime rt,
                                           Entity ent, ResourceLocation actId) {
        if (!(ent instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)) {
            src.sendFailure(Component.literal("Target entity is not an eligible MCA villager."));
            return 0;
        }
        Optional<ActivityDefinitionSpec> specOpt = rt.registry().get(actId.toString());
        if (specOpt.isEmpty()) {
            src.sendFailure(Component.literal("Unknown activity: " + actId));
            return 0;
        }
        ActivityDefinitionSpec spec = specOpt.get();
        ServerPlayer sp = src.getPlayer();
        boolean hasLoc = rt.locations().findBestLocation(src.getLevel(), npc.blockPosition(), spec.preferredLocationTypes(), 0).isPresent();
        var ctx = rt.invitations().buildEvaluationContext(
                src.getLevel(), npc, sp, spec, hasLoc, rt.activityManager().isEntityInActivity(npc.getUUID()));
        InvitationEvaluator.EvaluationResult eval = InvitationEvaluator.evaluate(spec, ctx, rt.registry().all());
        double prefScore = ctx.profile().scoreActivity(spec);
        src.sendSuccess(() -> Component.literal("Diagnosis [" + spec.id() + " / " + npc.getDisplayName().getString()
                + "]: decision=" + eval.decision() + ", reasonKey=" + eval.reasonKey()
                + ", score=" + String.format("%.2f", prefScore)
                + ", alt=" + eval.suggestedAlternativeActivityId().orElse("none")), false);
        return 1;
    }

    private static int explainAutonomy(CommandSourceStack src, ActivitiesRuntime rt, Entity ent) {
        if (!(ent instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)) {
            src.sendFailure(Component.literal("Target entity is not an eligible MCA villager."));
            return 0;
        }
        NpcPreferenceProfile prof = rt.preferences().getOrCreate(src.getLevel(), npc);
        boolean busy = rt.activityManager().isEntityInActivity(npc.getUUID());
        boolean mcaWork = McaCompat.hasChoreOrFollowOrStay(npc);
        boolean danger = rt.isInDangerOrRestrained(src.getLevel(), npc.getUUID());
        boolean external = rt.isBusyInExternalSystem(src.getLevel(), npc);
        src.sendSuccess(() -> Component.literal("Autonomy [" + npc.getDisplayName().getString() + "]: enabled="
                + ActivitiesConfig.COMMON.enableAutonomousNpcRecreation.get()
                + ", inActivity=" + busy + ", mcaBusy=" + mcaWork + ", danger=" + danger + ", externalBusy=" + external
                + ", baseline=" + prof.getBaselineView()), false);
        return 1;
    }

    private static int stopActivity(CommandSourceStack src, ActivitiesRuntime rt, String target) {
        if ("all".equalsIgnoreCase(target)) {
            int n = 0;
            for (ActivityInstanceState a : List.copyOf(rt.activityManager().activeInstances(src.getServer()))) {
                rt.activityManager().cancelActivity(src.getServer(), a.getInstanceId(), "admin_stopped");
                n++;
            }
            int finalN = n;
            src.sendSuccess(() -> Component.literal("Stopped " + finalN + " active activities."), true);
            return n;
        }
        try {
            UUID id = UUID.fromString(target);
            rt.activityManager().cancelActivity(src.getServer(), id, "admin_stopped");
            src.sendSuccess(() -> Component.literal("Stopped activity " + id), true);
            return 1;
        } catch (IllegalArgumentException e) {
            src.sendFailure(Component.literal("Specify 'all' or a valid activity UUID."));
            return 0;
        }
    }

    private static int recoverAll(CommandSourceStack src, ActivitiesRuntime rt) {
        rt.npcController().releaseAll(src.getServer());
        rt.seating().cleanupAll(src.getServer());
        for (ActivityInstanceState a : List.copyOf(rt.activityManager().activeInstances(src.getServer()))) {
            rt.activityManager().cancelActivity(src.getServer(), a.getInstanceId(), "admin_recovery");
        }
        src.sendSuccess(() -> Component.literal("Released all active NPC controllers and temporary seats."), true);
        return 1;
    }

    private static int recoverMatch(CommandSourceStack src, ActivitiesRuntime rt, String rawId) {
        try {
            UUID matchId = UUID.fromString(rawId);
            if (rt.tabletopGames().recoverSingleMatch(src.getServer(), matchId)) {
                src.sendSuccess(() -> Component.literal("Released tabletop match " + matchId + " cleanly without altering unrelated boards."), true);
                return 1;
            }
            src.sendFailure(Component.literal("No active or reserved tabletop match found for " + matchId));
            return 0;
        } catch (IllegalArgumentException ex) {
            src.sendFailure(Component.literal("Invalid match UUID: " + rawId));
            return 0;
        }
    }

    private static int recoverBoard(CommandSourceStack src, ActivitiesRuntime rt, BlockPos pos) {
        if (rt.tabletopGames().recoverSingleBoard(src.getLevel(), pos)) {
            src.sendSuccess(() -> Component.literal("Released tabletop reservation at " + pos.toShortString() + " without resetting board blocks."), true);
            return 1;
        }
        src.sendFailure(Component.literal("No active tabletop reservation at " + pos.toShortString()));
        return 0;
    }

    private static int recoverEntity(CommandSourceStack src, ActivitiesRuntime rt, Entity ent) {
        if (ent instanceof ServerPlayer sp) {
            rt.activityManager().leaveOrWithdrawPlayer(sp, "admin_recovery");
            rt.seating().standUp(sp);
        } else {
            rt.npcController().releaseNpc(src.getLevel(), ent.getUUID());
            rt.activityManager().getActivityForEntity(src.getServer(), ent.getUUID())
                    .ifPresent(a -> rt.activityManager().withdrawParticipant(
                            src.getServer(), a.getInstanceId(), ent.getUUID(), "admin_recovery"));
        }
        src.sendSuccess(() -> Component.literal("Recovered participant " + ent.getDisplayName().getString()), true);
        return 1;
    }

    private static int devStart(CommandSourceStack src, ActivitiesRuntime rt, ResourceLocation actId,
                                Entity ent, Entity opponentEnt) {
        if (!(ent instanceof LivingEntity npc) || !McaCompat.isMcaVillager(npc)) {
            src.sendFailure(Component.literal("Target must be an MCA villager."));
            return 0;
        }
        Optional<ActivityDefinitionSpec> specOpt = rt.registry().get(actId.toString());
        if (specOpt.isEmpty()) {
            src.sendFailure(Component.literal("Unknown activity: " + actId));
            return 0;
        }
        BlockPos p = npc.blockPosition();
        LocationAnchorSnapshot loc = rt.locations().findBestLocation(src.getLevel(), p, specOpt.get().preferredLocationTypes(), 0)
                .orElse(new LocationAnchorSnapshot(src.getLevel().dimension().location().toString(),
                        p.getX(), p.getY(), p.getZ(), "dev_anchor", "dev",
                        List.of(new LocationAnchorSnapshot.BlockCoord(p.getX(), p.getY(), p.getZ(), 0.0f)), "Dev Spot", ""));
        List<LivingEntity> participants;
        if (opponentEnt instanceof LivingEntity opp && !opp.getUUID().equals(npc.getUUID())) {
            participants = List.of(npc, opp);
        } else if (src.getPlayer() != null) {
            participants = List.of(src.getPlayer(), npc);
        } else if (src.getEntity() instanceof LivingEntity actor && !actor.getUUID().equals(npc.getUUID())) {
            participants = List.of(actor, npc);
        } else {
            participants = List.of(npc);
        }
        boolean autonomous = participants.stream().allMatch(McaCompat::isMcaVillager);
        var started = rt.activityManager().startDirectActivity(src.getLevel(), specOpt.get(), participants, loc, autonomous);
        if (started.isPresent()) {
            src.sendSuccess(() -> Component.literal("Started " + specOpt.get().id() + " -> " + started.get().getInstanceId()
                    + " @" + loc.x() + "," + loc.y() + "," + loc.z() + " (" + loc.blockKind() + ")"), true);
            return 1;
        }
        src.sendFailure(Component.literal("Could not start " + specOpt.get().id()));
        return 0;
    }

    private static int showAiStatus(CommandSourceStack src, ActivitiesRuntime rt) {
        src.sendSuccess(() -> Component.literal(rt.villagerOverhaul().statusSummary()), false);
        return 1;
    }

    private static int diagnoseNpcAi(CommandSourceStack src, ActivitiesRuntime rt, Entity ent) {
        if (!(ent instanceof net.minecraft.world.entity.Mob mob)) {
            src.sendFailure(Component.literal("Target must be a mob/villager."));
            return 0;
        }
        src.sendSuccess(() -> Component.literal(rt.villagerOverhaul().diagnoseNpc(src.getLevel(), mob)), false);
        return 1;
    }

    private static int showSettlementStatus(CommandSourceStack src, ActivitiesRuntime rt) {
        BlockPos origin = BlockPos.containing(src.getPosition());
        var cache = rt.villagerOverhaul().settlements().getOrScan(src.getLevel(), origin, rt.compatHub());
        var snap = cache.snapshot();
        src.sendSuccess(() -> Component.literal(String.format(
                "Settlement %s | pop=%d hungry=%d thirsty=%d | food=%d (raw=%d, seeds=%d, sev=%s) | drinks=%d waterSrc=%d (sev=%s) "
                        + "| crops=%d cookStations=%d beds=%d (sev=%s) shelters=%d containers=%d composters=%d disposal=%d activeDuties=%d",
                cache.key, snap.population(), snap.hungryVillagers(), snap.thirstyVillagers(),
                snap.readyFoodCount(), snap.rawFoodCount(), cache.seedReserveCount, snap.foodSeverity(),
                snap.drinkItemCount(), snap.waterSourceCount(), snap.waterSeverity(),
                snap.matureCropCount(), snap.usableHeatSourceCount(), snap.availableBedCount(), snap.bedSeverity(),
                cache.shelterSpots.size(), cache.communalContainers.size(), cache.composters.size(),
                cache.disposalReceptacles.size(), cache.activeDuties.size())), false);
        return 1;
    }

    private static int showLogisticsStatus(CommandSourceStack src, ActivitiesRuntime rt) {
        src.sendSuccess(() -> Component.literal(rt.villagerOverhaul().logistics().statusSummary()), false);
        return 1;
    }

    private static int classifyHeldItem(CommandSourceStack src, ActivitiesRuntime rt) {
        ServerPlayer sp = src.getPlayer();
        if (sp == null) {
            src.sendFailure(Component.translatable("msg.mcaactivities.logistics.player_only"));
            return 0;
        }
        var cache = rt.villagerOverhaul().settlements().getOrScan(src.getLevel(), sp.blockPosition(), rt.compatHub());
        String desc = rt.villagerOverhaul().logistics().classifier()
                .describeStack(src.getLevel(), sp.getMainHandItem(), cache, rt.reloadListener().sortingRules());
        src.sendSuccess(() -> Component.literal("[Logistics] " + desc), false);
        return 1;
    }
}
