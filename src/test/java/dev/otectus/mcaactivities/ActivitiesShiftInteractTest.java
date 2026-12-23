package dev.otectus.mcaactivities;

import dev.otectus.mcaactivities.ActivitiesForgeEvents.ShiftInteractAction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ActivitiesShiftInteractTest {

    @Test
    void bothEntityInteractEventsRunAtLowPrioritySoSecurityAndGiftBridgesRunFirst() throws Exception {
        Method specific = ActivitiesForgeEvents.class.getMethod(
                "onEntityInteractSpecific", PlayerInteractEvent.EntityInteractSpecific.class);
        SubscribeEvent specificAnn = specific.getAnnotation(SubscribeEvent.class);
        assertNotNull(specificAnn);
        assertEquals(EventPriority.LOW, specificAnn.priority());

        Method plain = ActivitiesForgeEvents.class.getMethod(
                "onEntityInteract", PlayerInteractEvent.EntityInteract.class);
        SubscribeEvent plainAnn = plain.getAnnotation(SubscribeEvent.class);
        assertNotNull(plainAnn);
        assertEquals(EventPriority.LOW, plainAnn.priority());
    }

    @Test
    void onlyEmptyHandJournalOrActiveMealFoodIsIntercepted() {
        assertEquals(ShiftInteractAction.OPEN_SELECTION,
                ActivitiesForgeEvents.classifyShiftInteract(true, false, false, false));
        assertEquals(ShiftInteractAction.OPEN_SELECTION,
                ActivitiesForgeEvents.classifyShiftInteract(false, true, false, false));
        assertEquals(ShiftInteractAction.OFFER_MEAL,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, true, true));

        assertEquals(ShiftInteractAction.PASS,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, true, false));
        assertEquals(ShiftInteractAction.PASS,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, false, false));
        assertEquals(ShiftInteractAction.PASS,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, false, true));
    }

    @Test
    void preciseClickDedupMatchesWithinOneTickAndExpiresAfterward() {
        ActivitiesForgeEvents events = new ActivitiesForgeEvents(null);
        UUID player = UUID.randomUUID();
        UUID npc = UUID.randomUUID();
        UUID otherNpc = UUID.randomUUID();

        events.recordPreciseClick(player, npc, InteractionHand.MAIN_HAND, 100L, InteractionResult.SUCCESS);

        var sameTick = events.echoPreciseClick(player, npc, InteractionHand.MAIN_HAND, 100L);
        assertNotNull(sameTick);
        assertTrue(sameTick.consumed());
        assertEquals(InteractionResult.SUCCESS, sameTick.consumedResult());

        var nextTick = events.echoPreciseClick(player, npc, InteractionHand.MAIN_HAND, 101L);
        assertNotNull(nextTick);
        assertTrue(nextTick.consumed());

        // Different target or hand must not collide
        assertNull(events.echoPreciseClick(player, otherNpc, InteractionHand.MAIN_HAND, 100L));
        assertNull(events.echoPreciseClick(player, npc, InteractionHand.OFF_HAND, 100L));

        // Expired after > 1 tick
        assertNull(events.echoPreciseClick(player, npc, InteractionHand.MAIN_HAND, 102L));

        // Pass-through decisions (null result) also dedup so plain EntityInteract does not retry
        events.recordPreciseClick(player, npc, InteractionHand.MAIN_HAND, 200L, null);
        var passThrough = events.echoPreciseClick(player, npc, InteractionHand.MAIN_HAND, 200L);
        assertNotNull(passThrough);
        assertFalse(passThrough.consumed());

        events.clearPreciseClick(player);
        assertNull(events.echoPreciseClick(player, npc, InteractionHand.MAIN_HAND, 200L));
    }
}
