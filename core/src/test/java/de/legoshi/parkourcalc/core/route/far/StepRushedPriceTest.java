package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepRushedPriceTest {

    private static final double NEAR_MISS = 0.2;
    private static final double WIDE_MISS = 1.0;

    @Test
    public void aNearMissMakesAnOrdinaryJumpCheaperThanAWideOne() {
        assertEquals(30.0, StepScout.doubts(false, NEAR_MISS, 0.0, 0), 1.0e-9);
        assertEquals(100.0, StepScout.doubts(false, WIDE_MISS, 0.0, 0), 1.0e-9);
    }

    @Test
    public void aJumpThatNeedsMoreSpeedGetsDearerWithEveryMiss() {
        double before = 200.0;
        for (int level = 0; level < 4; level++) {
            double after = StepScout.doubts(true, NEAR_MISS, 0.0, level);
            assertTrue(level + ": " + after + " after " + before, level > 2 ? after >= before : after > before);
            before = after;
        }
    }
}
