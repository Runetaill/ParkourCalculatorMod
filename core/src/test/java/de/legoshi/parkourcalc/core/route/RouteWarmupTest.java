package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RouteWarmupTest {

    private static final int MOST_MILLIS = 20_000;

    @Test
    public void thePracticeFindsAndShortensItsRouteAndEndsWhenAsked() throws InterruptedException {
        for (MovementRules rules : new MovementRules[]{MovementRules.V1_8_9, MovementRules.V1_12_2, MovementRules.V26_3}) {
            RouteWarmup practice = new RouteWarmup(rules, true);
            Thread run = new Thread(practice::run);
            run.start();
            long late = System.currentTimeMillis() + MOST_MILLIS;
            while (practice.routes < 3 && System.currentTimeMillis() < late) {
                Thread.sleep(5L);
            }
            assertTrue(rules.version + " " + practice.routes, practice.routes >= 3);
            practice.ends();
            run.join(3000L);
            assertFalse(rules.version, run.isAlive());
            assertNull(rules.version, practice.job);
        }
    }

    @Test
    public void aPracticeThatWasEndedBeforeItBeganDoesNothing() {
        RouteWarmup practice = new RouteWarmup(MovementRules.V1_8_9, true);
        practice.ends();
        practice.run();
        assertTrue(practice.routes == 0);
    }
}
