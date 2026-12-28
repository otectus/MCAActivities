package dev.otectus.mcaactivities.core.autonomy;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive unit verification of the shared Villager AI, Navigation &amp; Self-Sufficiency
 * overhaul core engines. Runs on both Forge 1.20.1 (Java 17) and NeoForge 1.21.1 (Java 21).
 */
class VillagerAutonomyOverhaulTest {

    // --- 1. Priority Arbitrator & Anti-Oscillation ---

    @Test
    void priorityHierarchyOrdersEmergenciesStaySurvivalAndRecreationCoherently() {
        var stayAndSleep = new VillagerPriorityArbiter.Context(
                false, false, false, true, false, true, true, true, true, true, false, true, true, true);
        assertEquals(VillagerPriorityTier.AUTHORITATIVE_STAY, VillagerPriorityArbiter.evaluateRaw(stayAndSleep),
                "Authoritative Stay must outrank survival wandering, shelter, dusk rest, work, and recreation");

        var drowningDuringStay = new VillagerPriorityArbiter.Context(
                true, false, false, true, false, false, false, false, false, false, false, false, false, false);
        assertEquals(VillagerPriorityTier.IMMINENT_ENVIRONMENTAL_DANGER,
                VillagerPriorityArbiter.evaluateRaw(drowningDuringStay),
                "Imminent drowning/fire danger must outrank Stay");

        var detainedDuringStay = new VillagerPriorityArbiter.Context(
                false, true, false, true, false, true, false, false, false, false, false, false, false, false);
        assertEquals(VillagerPriorityTier.EXTERNALLY_CONTROLLED,
                VillagerPriorityArbiter.evaluateRaw(detainedDuringStay),
                "Imprisonment/detention must outrank Stay and survival");

        var nocturnalGuardNight = new VillagerPriorityArbiter.Context(
                false, false, false, false, false, false, true, false, false, true, true, true, false, false);
        assertEquals(VillagerPriorityTier.PROFESSION_WORK,
                VillagerPriorityArbiter.evaluateRaw(nocturnalGuardNight),
                "Nocturnal/night-duty villagers must remain on profession duty instead of dusk rest/shelter");

        var proactiveHungry = new VillagerPriorityArbiter.Context(
                false, false, false, false, false, false, false, true, false, false, false, true, false, true);
        assertEquals(VillagerPriorityTier.PROACTIVE_SURVIVAL,
                VillagerPriorityArbiter.evaluateRaw(proactiveHungry),
                "Proactive survival must outrank routine work and voluntary recreation");
    }

    @Test
    void priorityArbiterPreventsRapidOscillationWhileAllowingHardInterrupts() {
        VillagerPriorityArbiter arbiter = new VillagerPriorityArbiter();
        var workCtx = new VillagerPriorityArbiter.Context(
                false, false, false, false, false, false, false, false, false, false, false, true, false, true);
        var recCtx = new VillagerPriorityArbiter.Context(
                false, false, false, false, false, false, false, false, false, false, false, false, false, true);

        assertEquals(VillagerPriorityTier.PROFESSION_WORK, arbiter.arbitrate(workCtx, 0L).tier());

        // Switching away while work is still active within hysteresis window is held
        var hold = arbiter.arbitrate(new VillagerPriorityArbiter.Context(
                false, false, false, false, false, false, false, false, false, false, false, true, false, true), 20L);
        assertEquals(VillagerPriorityTier.PROFESSION_WORK, hold.tier());
        assertFalse(hold.switched());

        // Alternating voluntary tiers inside a 200-tick window caps voluntary switches
        int switches = 0;
        for (int i = 1; i <= 12; i++) {
            long tick = i * 10L;
            var d = arbiter.arbitrate((i % 2 == 0) ? workCtx : recCtx, tick);
            if (d.switched()) switches++;
        }
        assertTrue(switches <= 4, "Voluntary switching must be damped against oscillation, got " + switches);

        // Hard interrupt (combat) preempts immediately regardless of window or hysteresis
        var combatCtx = new VillagerPriorityArbiter.Context(
                false, false, true, false, false, false, false, false, false, false, false, true, false, false);
        var hard = arbiter.arbitrate(combatCtx, 125L);
        assertEquals(VillagerPriorityTier.COMBAT_OR_PANIC, hard.tier());
        assertTrue(hard.switched());
    }

    // --- 2. Progressive Stuck Recovery (1s / 2s / 5s / 8s) ---

    @Test
    void progressiveStuckRecoveryFollowsExact1s2s5s8sEscalation() {
        ProgressiveStuckTracker tracker = new ProgressiveStuckTracker();
        long key = UnreachableTargetMemory.packKey(100, 64, 100);

        // Initial seed tick
        assertEquals(ProgressiveStuckTracker.Action.NONE,
                tracker.update(true, false, key, 10.0, 64.0, 10.0, 12.0, 5));

        int localAt = -1, repathAt = -1, stepAt = -1, abandonAt = -1;
        for (int t = 5; t <= 200; t += 5) {
            ProgressiveStuckTracker.Action a = tracker.update(true, false, key, 10.05, 64.0, 10.02, 12.0, 5);
            if (a == ProgressiveStuckTracker.Action.LOCAL_CORRECTION) {
                assertEquals(-1, localAt, "LOCAL_CORRECTION must fire once");
                localAt = t;
            } else if (a == ProgressiveStuckTracker.Action.RECALCULATE_ROUTE) {
                assertEquals(-1, repathAt, "RECALCULATE_ROUTE must fire once");
                repathAt = t;
            } else if (a == ProgressiveStuckTracker.Action.SAFE_REPOSITION) {
                assertEquals(-1, stepAt, "SAFE_REPOSITION must fire once");
                stepAt = t;
            } else if (a == ProgressiveStuckTracker.Action.ABANDON_DESTINATION) {
                assertEquals(-1, abandonAt, "ABANDON_DESTINATION must fire once");
                abandonAt = t;
            }
        }
        assertEquals(20, localAt, "1s local correction expected at 20t");
        assertEquals(40, repathAt, "2s route recalc expected at 40t");
        assertEquals(100, stepAt, "5s safe reposition expected at 100t");
        assertEquals(160, abandonAt, "8s abandon expected at 160t");
    }

    @Test
    void progressiveStuckIgnoresIntentionalStationaryStatesAndResetsOnProgress() {
        ProgressiveStuckTracker tracker = new ProgressiveStuckTracker();
        long key = UnreachableTargetMemory.packKey(50, 64, 50);

        for (int t = 0; t < 400; t += 5) {
            assertEquals(ProgressiveStuckTracker.Action.NONE,
                    tracker.update(true, true, key, 5.0, 64.0, 5.0, 10.0, 5),
                    "Stationary villagers (sleeping/working/conversing/staying) must never trigger stuck recovery");
        }
        assertEquals(0, tracker.stuckTicks());

        // Forward progress resets stuck timer before 1s threshold
        tracker.update(true, false, key, 0.0, 64.0, 0.0, 10.0, 5);
        tracker.update(true, false, key, 0.0, 64.0, 0.0, 10.0, 15);
        assertEquals(15, tracker.stuckTicks());
        assertEquals(ProgressiveStuckTracker.Action.NONE,
                tracker.update(true, false, key, 1.0, 64.0, 0.0, 9.0, 5));
        assertEquals(0, tracker.stuckTicks());
    }

    @Test
    void progressiveStuckDoesNotResetOnVerticalJumpOrSidewaysJostleAndAbandonsOscillation() {
        ProgressiveStuckTracker jumpTracker = new ProgressiveStuckTracker();
        long key = UnreachableTargetMemory.packKey(20, 64, 20);
        jumpTracker.update(true, false, key, 10.0, 64.0, 10.0, 10.0, 5);

        // Simulate jumping vertically (dy = +0.55) and small crowd shoves (0.35m sideways) without getting closer
        boolean abandoned = false;
        for (int t = 5; t <= 200; t += 5) {
            double y = (t % 10 == 0) ? 64.55 : 64.0;
            double z = 10.0 + ((t % 15 == 0) ? 0.35 : -0.20);
            ProgressiveStuckTracker.Action a = jumpTracker.update(true, false, key, 10.0, y, z, 10.0, 5);
            if (a == ProgressiveStuckTracker.Action.ABANDON_DESTINATION) {
                abandoned = true;
                assertEquals(160, t, "Vertical bounce & small jostle must never delay 8s abandon");
                break;
            }
        }
        assertTrue(abandoned, "Jumping/jostling against a wall must still escalate to ABANDON_DESTINATION");

        // Simulate wide sideways oscillation (2.0 blocks back and forth along a wall) with zero goal reduction
        ProgressiveStuckTracker oscTracker = new ProgressiveStuckTracker();
        oscTracker.update(true, false, key, 10.0, 64.0, 10.0, 10.0, 5);
        boolean oscAbandoned = false;
        for (int t = 5; t <= 300; t += 5) {
            double z = 10.0 + (((t / 15) % 2 == 0) ? 2.0 : -2.0);
            if (oscTracker.update(true, false, key, 10.0, 64.0, z, 10.0, 5)
                    == ProgressiveStuckTracker.Action.ABANDON_DESTINATION) {
                oscAbandoned = true;
                break;
            }
        }
        assertTrue(oscAbandoned, "Endless sideways pacing without goal progress must eventually abandon");
    }

    // --- 3. Water Recovery (3s shoreline, 10s dry land, immediate drowning) ---

    @Test
    void waterRecoveryTriggersShorelineAt3sDryLandAt10sAndImmediateDrowningRescue() {
        WaterRecoveryTracker tracker = new WaterRecoveryTracker();

        boolean sawShore = false;
        int shoreTick = -1;
        int dryTick = -1;
        for (int t = 5; t <= 220; t += 5) {
            WaterRecoveryTracker.Action a = tracker.update(true, false, 300, false, true, t, 5);
            if (a == WaterRecoveryTracker.Action.SEEK_SHORELINE && !sawShore) {
                sawShore = true;
                shoreTick = t;
            }
            if (a == WaterRecoveryTracker.Action.REPOSITION_DRY_LAND && dryTick < 0) {
                dryTick = t;
            }
        }
        assertEquals(60, shoreTick, "Shoreline seek expected at 3s (60t)");
        assertEquals(200, dryTick, "Dry-land reposition expected at 10s (200t)");

        // Imminent drowning triggers immediately on first tick
        WaterRecoveryTracker drownTracker = new WaterRecoveryTracker();
        assertEquals(WaterRecoveryTracker.Action.DROWNING_EMERGENCY_RESCUE,
                drownTracker.update(true, true, 50, false, true, 100L, 5));

        // Confined villager cannot reposition out of water after 10s
        WaterRecoveryTracker confined = new WaterRecoveryTracker();
        for (int t = 5; t <= 300; t += 5) {
            assertNotEquals(WaterRecoveryTracker.Action.REPOSITION_DRY_LAND,
                    confined.update(true, false, 300, false, false, t, 5));
        }
    }

    // --- 4. Hole & Enclosure Recovery vs Intentional Confinement ---

    @Test
    void holeRecoveryRescuesAccidentalPitButStrictlyRespectsPrisonAndConfinement() {
        HoleEnclosureTracker accidental = new HoleEnclosureTracker();
        boolean sawConventional = false;
        boolean sawReposition = false;
        for (int t = 5; t <= 120; t += 5) {
            HoleEnclosureTracker.Action a = accidental.update(
                    true, false, false, HoleEnclosureTracker.ConfinementSignals.none(), t, 5);
            if (a == HoleEnclosureTracker.Action.ATTEMPT_CONVENTIONAL_ESCAPE) sawConventional = true;
            if (a == HoleEnclosureTracker.Action.VALIDATED_ESCAPE_REPOSITION) sawReposition = true;
        }
        assertTrue(sawConventional, "Should attempt conventional escape first");
        assertTrue(sawReposition, "Should reposition out of accidental pit when no conventional exit exists");

        // When conventional exit exists, NEVER teleports
        HoleEnclosureTracker climbable = new HoleEnclosureTracker();
        for (int t = 5; t <= 200; t += 5) {
            assertNotEquals(HoleEnclosureTracker.Action.VALIDATED_ESCAPE_REPOSITION,
                    climbable.update(true, true, false, HoleEnclosureTracker.ConfinementSignals.none(), t, 5));
        }

        // Every intentional confinement signal blocks escape completely
        HoleEnclosureTracker.ConfinementSignals[] prisons = {
                new HoleEnclosureTracker.ConfinementSignals(true, false, false, false, false),
                new HoleEnclosureTracker.ConfinementSignals(false, true, false, false, false),
                new HoleEnclosureTracker.ConfinementSignals(false, false, true, false, false),
                new HoleEnclosureTracker.ConfinementSignals(false, false, false, true, false),
                new HoleEnclosureTracker.ConfinementSignals(false, false, false, false, true)
        };
        for (var sig : prisons) {
            HoleEnclosureTracker prisonTracker = new HoleEnclosureTracker();
            for (int t = 5; t <= 300; t += 5) {
                assertEquals(HoleEnclosureTracker.Action.NONE,
                        prisonTracker.update(true, false, false, sig, t, 5),
                        "Intentional confinement must block hole/enclosure escape: " + sig);
            }
        }
    }

    // --- 5. Unreachable Target Memory & Dynamic Block-Change Invalidation ---

    @Test
    void unreachableMemoryBackoffsExpiresAndInvalidatesNearWorldChanges() {
        UnreachableTargetMemory mem = new UnreachableTargetMemory(4);
        mem.markUnreachable(10, 64, 10, 100L);
        assertTrue(mem.isUnreachable(10, 64, 10, 499L));
        assertFalse(mem.isUnreachable(10, 64, 10, 500L), "First failure TTL is 400t");

        // Repeated failure backs off to 800t
        mem.markUnreachable(10, 64, 10, 100L);
        mem.markUnreachable(10, 64, 10, 200L);
        assertTrue(mem.isUnreachable(10, 64, 10, 999L));

        // Dynamic block change nearby invalidates target immediately
        assertEquals(1, mem.invalidateNear(13, 64, 10, 8));
        assertFalse(mem.isUnreachable(10, 64, 10, 250L));

        // Bounded LRU eviction
        for (int i = 0; i < 10; i++) {
            mem.markUnreachable(i * 20, 64, 0, 1000L + i);
        }
        assertEquals(4, mem.size(), "LRU cap must be strictly enforced");
    }

    // --- 6. Crowd Yielding & Shared Destination Claims ---

    @Test
    void crowdYieldIsStrictlyAntiSymmetricAndClaimsPreventDoubleBooking() {
        UUID a = UUID.fromString("00000000-0000-0000-0000-000000000001");
        UUID b = UUID.fromString("00000000-0000-0000-0000-000000000002");

        // Equal tier: one proceeds, one yields (zero deadlock)
        var dA = CrowdYieldCoordinator.resolveMutualObstruction(a, VillagerPriorityTier.PROFESSION_WORK, false,
                b, VillagerPriorityTier.PROFESSION_WORK, false, 15);
        var dB = CrowdYieldCoordinator.resolveMutualObstruction(b, VillagerPriorityTier.PROFESSION_WORK, false,
                a, VillagerPriorityTier.PROFESSION_WORK, false, 15);
        assertEquals(CrowdYieldCoordinator.YieldDecision.PROCEED, dA);
        assertEquals(CrowdYieldCoordinator.YieldDecision.STEP_ASIDE, dB);

        // Doorway rule: villager already inside doorway clears it while outside villager waits briefly
        var dOut = CrowdYieldCoordinator.resolveMutualObstruction(a, VillagerPriorityTier.IDLE, false,
                b, VillagerPriorityTier.IDLE, true, 15);
        var dIn = CrowdYieldCoordinator.resolveMutualObstruction(b, VillagerPriorityTier.IDLE, true,
                a, VillagerPriorityTier.IDLE, false, 15);
        assertEquals(CrowdYieldCoordinator.YieldDecision.WAIT_SHORT, dOut);
        assertEquals(CrowdYieldCoordinator.YieldDecision.PROCEED, dIn);

        // Persistent congestion escalates to alternate route
        assertEquals(CrowdYieldCoordinator.YieldDecision.REROUTE_ALTERNATE,
                CrowdYieldCoordinator.resolveMutualObstruction(b, VillagerPriorityTier.IDLE, false,
                        a, VillagerPriorityTier.CRITICAL_SURVIVAL, false, 45));

        // Destination claims expire cleanly and prevent duplicate reservation
        CrowdYieldCoordinator claims = new CrowdYieldCoordinator();
        assertTrue(claims.tryClaim("bed:42", a, "bed", 100L, 60L));
        assertFalse(claims.tryClaim("bed:42", b, "bed", 120L, 60L));
        assertTrue(claims.isClaimedByOther("bed:42", b, 120L));
        assertFalse(claims.isClaimedByOther("bed:42", a, 120L));
        assertTrue(claims.tryClaim("bed:42", b, "bed", 160L, 60L), "Expired claim must transfer cleanly");

        // Multi-slot shared resource claims enforce capacity and count other claimants accurately
        UUID c = UUID.fromString("00000000-0000-0000-0000-000000000003");
        assertTrue(claims.tryReserveSlot("food_chest:7", a, "food_chest", 2, 200L, 60L));
        assertTrue(claims.tryReserveSlot("food_chest:7", b, "food_chest", 2, 200L, 60L));
        assertEquals(2, claims.countOtherClaimants("food_chest:7", c, 210L));
        assertEquals(1, claims.countOtherClaimants("food_chest:7", a, 210L));
        assertFalse(claims.tryReserveSlot("food_chest:7", c, "food_chest", 2, 210L, 60L),
                "Third villager must be rejected when shared chest capacity is 2");
        claims.release("food_chest:7", a);
        assertTrue(claims.tryReserveSlot("food_chest:7", c, "food_chest", 2, 220L, 60L),
                "Releasing a slot must allow another villager to claim it");
    }

    // --- 7. Settlement Shortage Planner & Anti-Hoarding Ration Policy ---

    @Test
    void settlementPlannerCoordinatesShortagesWithoutHoardingOrDuplication() {
        var policy = SettlementShortagePlanner.RationPolicy.DEFAULT;
        assertEquals(3, policy.foodWithdrawAmount(0, false));
        assertEquals(0, policy.foodWithdrawAmount(3, false), "Must not withdraw beyond target reserve");
        assertEquals(3, policy.surplusFoodToDeposit(8), "Surplus above maxCarry=5 must be deposited");

        var criticalDepletion = new SettlementShortagePlanner.SupplySnapshot(
                8, 2, 4, 0, 2, 10, 1, 4, 4, 5);
        assertEquals(SettlementShortagePlanner.Severity.CRITICAL, criticalDepletion.foodSeverity());
        assertEquals(SettlementShortagePlanner.Severity.CRITICAL, criticalDepletion.waterSeverity());
        assertEquals(SettlementShortagePlanner.Severity.LOW, criticalDepletion.bedSeverity());

        // Surplus carrier shares with dependent first
        assertEquals(SettlementShortagePlanner.Duty.SHARE_WITH_DEPENDENT,
                SettlementShortagePlanner.selectDuty(criticalDepletion, "minecraft:none", false, false,
                        3, 0, 2, 0, true, 0, 0, 0, policy));

        // Over-carrying villager deposits surplus to prevent hoarding
        assertEquals(SettlementShortagePlanner.Duty.DEPOSIT_SURPLUS_STORAGE,
                SettlementShortagePlanner.selectDuty(criticalDepletion, "minecraft:farmer", false, false,
                        7, 0, 1, 0, false, 0, 0, 0, policy));

        // Cook cooks raw food; farmer harvests mature crops; child & guard on duty stay off chores
        assertEquals(SettlementShortagePlanner.Duty.COOK_RAW_FOOD,
                SettlementShortagePlanner.selectDuty(criticalDepletion, "townstead:cook", false, false,
                        1, 3, 1, 0, false, 0, 0, 0, policy));
        assertEquals(SettlementShortagePlanner.Duty.HARVEST_AND_REPLANT_CROPS,
                SettlementShortagePlanner.selectDuty(criticalDepletion, "minecraft:farmer", false, false,
                        1, 0, 1, 0, false, 0, 0, 0, policy));
        assertEquals(SettlementShortagePlanner.Duty.NONE,
                SettlementShortagePlanner.selectDuty(criticalDepletion, "minecraft:none", true, false,
                        0, 0, 0, 0, false, 0, 0, 0, policy));
        assertEquals(SettlementShortagePlanner.Duty.NONE,
                SettlementShortagePlanner.selectDuty(criticalDepletion, "mca:guard", false, true,
                        0, 0, 0, 0, false, 0, 0, 0, policy));

        // Farmer carrying excess harvested wheat/raw produce deposits it so cooks can process it
        assertEquals(SettlementShortagePlanner.Duty.DEPOSIT_SURPLUS_STORAGE,
                SettlementShortagePlanner.selectDuty(criticalDepletion, "minecraft:farmer", false, false,
                        1, 0, 18, 1, 0, false, 0, 0, 0, policy));

        // Raw beef with ZERO heat sources must NOT trigger COOK_RAW_FOOD, whereas 3 wheat CAN bake bread without heat
        var noHeat = new SettlementShortagePlanner.SupplySnapshot(4, 0, 2, 4, 2, 0, 0, 4, 2, 0);
        assertNotEquals(SettlementShortagePlanner.Duty.COOK_RAW_FOOD,
                SettlementShortagePlanner.selectDuty(noHeat, "townstead:cook", false, false,
                        0, 4, 0, 1, 0, false, 0, 0, 0, policy));
        assertEquals(SettlementShortagePlanner.Duty.COOK_RAW_FOOD,
                SettlementShortagePlanner.selectDuty(noHeat, "townstead:cook", false, false,
                        0, 0, 3, 1, 0, false, 0, 0, 0, policy));
    }

    // --- 8. Time-Skip & Unload Burst Sanitizer ---

    @Test
    void timeSkipSanitizerLeavesNormalDrainUntouchedAndClampsAbnormalJumps() {
        TimeSkipDeltaSanitizer sanitizer = new TimeSkipDeltaSanitizer();
        assertFalse(sanitizer.observe(1000L, 1000L).abnormalGapOrSkip());

        // Normal 20-tick step: NO intervention
        var normal = sanitizer.observe(1020L, 1020L);
        assertFalse(normal.abnormalGapOrSkip());
        assertEquals(50, TimeSkipDeltaSanitizer.clampSuddenLoss(80, 50, 2, normal.abnormalGapOrSkip()),
                "Normal ticks must NEVER alter genuine survival drain");

        // Player sleeps through night: gameTime +20, dayTime +11000
        var sleepSkip = sanitizer.observe(1040L, 12020L);
        assertTrue(sleepSkip.abnormalGapOrSkip());
        assertTrue(sleepSkip.wasTimeSkip());
        assertEquals(78, TimeSkipDeltaSanitizer.clampSuddenLoss(80, 35, 2, sleepSkip.abnormalGapOrSkip()));
        assertEquals(4, TimeSkipDeltaSanitizer.clampSuddenGain(4, 18, 0, sleepSkip.abnormalGapOrSkip()));

        // Chunk unload gap: gameTime +5000, dayTime +5000
        var unload = sanitizer.observe(6040L, 17020L);
        assertTrue(unload.abnormalGapOrSkip());
        assertTrue(unload.wasUnloadGap());
    }

    // --- 9. Stay, Follow & Distance-Scaled Dusk Recall ---

    @Test
    void stayFollowAndDuskRecallPoliciesEnforceSafetyAndResponsiveness() {
        assertEquals(StayAndFollowPolicy.StayAction.RETURN_TO_ANCHOR,
                StayAndFollowPolicy.evaluateStay(3.5, true, true));
        assertEquals(StayAndFollowPolicy.StayAction.STATIONARY_SELF_CARE,
                StayAndFollowPolicy.evaluateStay(0.5, true, true));
        assertEquals(StayAndFollowPolicy.StayAction.HOLD_POSITION,
                StayAndFollowPolicy.evaluateStay(0.5, false, true));

        // Separated follower safely teleports; obstructed follower at 12 blocks after 5s teleports
        assertEquals(StayAndFollowPolicy.FollowAction.SAFE_CATCH_UP_TELEPORT,
                StayAndFollowPolicy.evaluateFollow(true, true, false, false, false, true, 25.0, 0, 100L));
        assertEquals(StayAndFollowPolicy.FollowAction.SAFE_CATCH_UP_TELEPORT,
                StayAndFollowPolicy.evaluateFollow(true, true, false, false, false, true, 12.0, 100, 100L));

        // Dimension mismatch, combat, Stay, detention, or unsafe target blocks catch-up teleport
        assertEquals(StayAndFollowPolicy.FollowAction.HOLD_FOR_SAFETY,
                StayAndFollowPolicy.evaluateFollow(false, true, false, false, false, true, 50.0, 200, 200L));
        assertEquals(StayAndFollowPolicy.FollowAction.HOLD_FOR_SAFETY,
                StayAndFollowPolicy.evaluateFollow(true, true, true, false, false, true, 50.0, 200, 200L));
        assertEquals(StayAndFollowPolicy.FollowAction.HOLD_FOR_SAFETY,
                StayAndFollowPolicy.evaluateFollow(true, true, false, true, false, true, 50.0, 200, 200L));
        assertEquals(StayAndFollowPolicy.FollowAction.BRISK_FOLLOW,
                StayAndFollowPolicy.evaluateFollow(true, true, false, false, false, false, 30.0, 200, 200L),
                "Unsafe landing zone must fall back to walking, never teleport into hazards");

        // Distance-scaled dusk recall starts significantly earlier for distant wanderers
        assertTrue(StayAndFollowPolicy.duskRecallStartTime(120.0) < StayAndFollowPolicy.duskRecallStartTime(10.0));
        assertTrue(StayAndFollowPolicy.isWithinDuskOrNightRecallWindow(11000L, 120.0));
        assertFalse(StayAndFollowPolicy.isWithinDuskOrNightRecallWindow(11000L, 10.0));
    }
}
