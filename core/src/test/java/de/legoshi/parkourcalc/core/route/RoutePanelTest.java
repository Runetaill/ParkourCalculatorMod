package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.RouteSight;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RoutePanelTest {

    private static RouteSight sight(int tries, double misses) {
        RouteSight sight = new RouteSight();
        sight.stuck = new double[]{-0.4, 65.0, -2153.4, 1188.5, 66.5, -2149.5};
        sight.stuckTries = tries;
        sight.stuckShort = misses;
        return RouteWire.read(RouteWire.json(sight), RouteSight.class).blocks();
    }

    @Test
    public void aFailingJumpNamesItsBlocksAndHeights() {
        RouteSight sight = sight(3, 0.1);
        assertEquals("-1 65 -2154 to 1188 66.50 -2150", RoutePanel.jump(sight));
        sight.stuckPad = new double[]{1183.2, 1184.6, -2154.1, -2152.9, 65.0};
        assertEquals("1183 65 -2154 to 1188 66.50 -2150", RoutePanel.jump(sight));
    }

    @Test
    public void triesTellHowFarTheNearestOneMissed() {
        assertEquals("412 times · 0.07b short at best", RoutePanel.triedFor(sight(412, 0.067)));
        assertEquals("1 time", RoutePanel.triedFor(sight(1, Double.NaN)));
    }
}
