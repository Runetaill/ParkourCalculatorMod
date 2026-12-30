package de.legoshi.parkourcalc.core.route.hop;

import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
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

    @Test
    public void aMoveAndItsCutInOneGiveTheSameAsOneAfterTheOther() {
        Random random = new Random(7);
        int cut = 0;
        int missed = 0;
        for (int i = 0; i < 20_000; i++) {
            HopShade shade = new HopShade(new double[]{0.0, random.nextDouble(), 0.0, random.nextDouble()}, 0.3 * random.nextDouble());
            for (int tick = random.nextInt(4); tick > 0; tick--) {
                shade = shade.moved(0.02, 0.91);
                if (random.nextBoolean()) {
                    shade.rests();
                }
            }
            double push = 0.1 * random.nextDouble();
            double x = 2.0 * random.nextDouble() - 1.0;
            double z = 2.0 * random.nextDouble() - 1.0;
            double[] rect = {x, x + 1.5 * random.nextDouble(), z, z + 1.5 * random.nextDouble()};
            HopShade both = shade.movedWithin(push, 0.91, rect);
            HopShade each = shade.moved(push, 0.91).within(rect);
            if (each == null) {
                missed++;
                assertNull(both);
                continue;
            }
            cut += each.corners().length == shade.moved(push, 0.91).corners().length ? 0 : 1;
            assertArrayEquals(each.corners(), both.corners(), 0.0);
            assertArrayEquals(each.box(), both.box(), 0.0);
            both.rests();
            assertArrayEquals(each.corners(), both.corners(), 0.0);
            for (int way = 0; way < HopShade.WAYS; way++) {
                assertEquals(each.end(way), both.end(way));
            }
        }
        assertTrue(cut > 1000);
        assertTrue(missed > 1000);
    }
}
