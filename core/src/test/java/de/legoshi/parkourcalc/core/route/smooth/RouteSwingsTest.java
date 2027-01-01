package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Path;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RouteSwingsTest {

    private static Path way(int jump, float... yaws) {
        int[] keys = new int[yaws.length];
        keys[jump] = FastMovement.JUMP;
        return new Path(keys, yaws, 0.0F, 0, null);
    }

    @Test
    public void harderTurnsAreRefused() {
        RouteSwings swings = new RouteSwings(0.0, way(5, 0, 10, 20, 30, 40, 40));
        assertFalse(swings.allows(way(5, 0, 0, 40, 40, 40, 40)));
        assertTrue(swings.allows(way(5, 0, 10, 20, 30, 40, 40)));
        assertTrue(swings.allows(way(5, 0, 10.1F, 20, 30, 40, 40)));
        assertTrue(swings.allows(way(5, 8, 16, 24, 32, 40, 40)));
    }

    @Test
    public void moreHardTurnsAreRefusedEvenWithLessTurning() {
        RouteSwings swings = new RouteSwings(0.0, way(5, 0, 50, 50, 50, 50, 50));
        assertFalse(swings.allows(way(1, 0, 31, 0, 0, 0, 0)));
        assertTrue(swings.allows(way(5, 0, 31, 31, 31, 31, 31)));
    }

    @Test
    public void aFlickMayTakeThePlaceOfHarderTurns() {
        RouteSwings swings = new RouteSwings(0.0, way(1, -30, 15, 60, 60, 60, 60));
        assertTrue(swings.allows(way(1, 0, -45, 0, 5, 10, 15)));
    }

    @Test
    public void aFlickInPlaceOfAsManyHardTurnsIsRefused() {
        RouteSwings swings = new RouteSwings(0.0, way(1, 0, 40, 80, 80, 80, 80));
        assertFalse(swings.allows(way(1, 0, 35, 0, 0, 0, 0)));
        assertTrue(swings.allows(way(1, 0, 35, 70, 70, 70, 70)));
    }

    @Test
    public void manySmallStepsDoNotAddUp() {
        RouteSwings swings = new RouteSwings(0.0, way(1, 0, 0, 0, 30));
        float yaw = 30.0F;
        while (swings.allows(way(1, 0, 0, 0, yaw))) {
            swings.shows(way(1, 0, 0, 0, yaw));
            yaw += 0.1F;
        }
        assertTrue(yaw < 31.0F);
    }

    @Test
    public void theCalmestWayShownCounts() {
        RouteSwings swings = new RouteSwings(0.0, way(1, 0, 0, 0, 30));
        swings.shows(way(1, 0, 0, 0, 10));
        assertFalse(swings.allows(way(1, 0, 0, 0, 20)));
    }
}
