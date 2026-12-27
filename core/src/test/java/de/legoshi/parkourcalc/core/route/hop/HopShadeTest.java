package de.legoshi.parkourcalc.core.route.hop;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HopShadeTest {

    private static final double JUMP = 0.42;
    private static final double DRAG = 0.546;
    private static final double[] FLOOR = {0.0, 2.0, 0.0, 2.0};

    @Test
    public void aFasterStateIsNotInsideASlowerOneOnTheSamePlace() {
        HopShade slow = new HopShade(FLOOR, 0.1);
        HopShade fast = new HopShade(FLOOR, 0.3);
        assertTrue(fast.spans(slow));
        assertFalse(fast.inside(slow));
        assertTrue(slow.inside(fast));
    }

    @Test
    public void onlyAClearlyFasterStateCountsAsFaster() {
        HopShade known = new HopShade(1.0, 1.0, 0.1, -0.2);
        assertTrue(known.slowerThan(known, 0.0));
        assertTrue(new HopShade(1.2, 1.0, 0.15, -0.2).slowerThan(known, 0.08));
        assertFalse(new HopShade(1.2, 1.0, 0.2, -0.2).slowerThan(known, 0.08));
        assertFalse(new HopShade(1.2, 1.0, 0.1, -0.3).slowerThan(known, 0.08));
        assertTrue(new HopShade(1.2, 1.0, 0.0, 0.0).slowerThan(known, 0.08));
    }

    @Test
    public void aStateIsInsideItselfAlsoAfterMoving() {
        HopShade shade = new HopShade(1.0, 1.0, 0.1, -0.2);
        for (int i = 0; i < 6; i++) {
            assertTrue("after " + i + " ticks", shade.inside(shade));
            shade = shade.moved(0.13, DRAG);
        }
    }

    @Test
    public void lessPushStaysInsideMorePush() {
        HopShade start = new HopShade(FLOOR, 0.2);
        assertTrue(start.moved(0.1, DRAG).inside(start.moved(0.3, DRAG)));
        assertFalse(start.moved(0.3, DRAG).inside(start.moved(0.1, DRAG)));
    }

    @Test
    public void aJumpUnderALowCeilingTakesAsLongAsTheRoomAboveAllows() {
        assertEquals(2, HopRunup.low(0.0125, JUMP));
        assertEquals(3, HopRunup.low(0.2, JUMP));
        assertEquals(4, HopRunup.low(0.3, JUMP));
    }
}
