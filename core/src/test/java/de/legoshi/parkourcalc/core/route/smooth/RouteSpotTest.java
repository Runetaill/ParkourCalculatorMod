package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RouteSpotTest {

    @Test
    public void aPlayerOnTheGroundFarBelowTheSpotHasNotReachedIt() {
        FastPlayer there = new FastPlayer();
        there.posX = 3.5;
        there.posY = 85.0;
        there.posZ = -2.5;
        there.onGround = true;
        GoalReach spot = GoalReach.of(new RouteSpot(there));
        assertTrue(spot.reached(there));
        FastPlayer below = there.copy();
        below.posY = 77.0;
        assertFalse(spot.reached(below));
    }
}
