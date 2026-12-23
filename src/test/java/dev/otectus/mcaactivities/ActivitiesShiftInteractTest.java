package dev.otectus.mcaactivities;

import dev.otectus.mcaactivities.ActivitiesForgeEvents.ShiftInteractAction;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class ActivitiesShiftInteractTest {

    @Test
    void entityInteractRunsAtLowPrioritySoSecurityAndGiftBridgesRunFirst() throws Exception {
        Method m = ActivitiesForgeEvents.class.getMethod("onEntityInteract", PlayerInteractEvent.EntityInteract.class);
        SubscribeEvent ann = m.getAnnotation(SubscribeEvent.class);
        assertNotNull(ann);
        assertEquals(EventPriority.LOW, ann.priority());
    }

    @Test
    void onlyEmptyHandJournalOrActiveMealFoodIsIntercepted() {
        assertEquals(ShiftInteractAction.OPEN_SELECTION,
                ActivitiesForgeEvents.classifyShiftInteract(true, false, false, false));
        assertEquals(ShiftInteractAction.OPEN_SELECTION,
                ActivitiesForgeEvents.classifyShiftInteract(false, true, false, false));
        assertEquals(ShiftInteractAction.OFFER_MEAL,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, true, true));

        // Edible food outside a meal activity passes through cleanly
        assertEquals(ShiftInteractAction.PASS,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, true, false));
        // Arbitrary held items (sword, bouquet, lead, ring, sand bottle, quest item) pass through cleanly
        assertEquals(ShiftInteractAction.PASS,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, false, false));
        assertEquals(ShiftInteractAction.PASS,
                ActivitiesForgeEvents.classifyShiftInteract(false, false, false, true));
    }
}
