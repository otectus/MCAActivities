package dev.otectus.mcaactivities.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PlayerOrderWatchTest {
    @Test
    void aChoreFollowOrStayGivenDuringTheActivityEndsIt() {
        PlayerOrderWatch watch = new PlayerOrderWatch();
        assertFalse(watch.orderGiven(false, false, false));
        assertFalse(watch.orderGiven(false, true, false), "talking alone is not an order");
        assertTrue(watch.orderGiven(true, true, false));
    }

    @Test
    void anOrderOlderThanTheActivityDoesNotCountUntilItIsGivenAgain() {
        PlayerOrderWatch watch = new PlayerOrderWatch();
        assertFalse(watch.orderGiven(true, false, false));
        assertFalse(watch.orderGiven(true, false, false));
        assertFalse(watch.orderGiven(false, false, false));
        assertTrue(watch.orderGiven(true, false, false));
    }

    @Test
    void aNaturalWalkDoesNotBecomeAnOrderWhenTheMenuOpensOrCloses() {
        PlayerOrderWatch watch = new PlayerOrderWatch();
        assertFalse(watch.orderGiven(false, false, false));
        assertFalse(watch.orderGiven(false, true, true));
        assertFalse(watch.orderGiven(false, false, true));
    }

    @Test
    void goingHomeCountsOnlyRightAfterAPlayerSpokeToTheVillager() {
        PlayerOrderWatch watch = new PlayerOrderWatch();
        assertFalse(watch.orderGiven(false, false, true), "villagers also walk home by themselves");
        assertFalse(watch.orderGiven(false, true, false));
        assertTrue(watch.orderGiven(false, false, true));
        for (int i = 0; i < PlayerOrderWatch.ATTENTION_TICKS; i++) {
            watch.orderGiven(false, false, false);
        }
        assertFalse(watch.orderGiven(false, false, true));
    }
}
