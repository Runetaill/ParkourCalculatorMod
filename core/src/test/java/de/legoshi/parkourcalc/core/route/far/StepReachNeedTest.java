package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepReachNeedTest {

    @Test
    public void aJumpOnTheLevelFliesTwelveTicks() {
        assertEquals(12, StepReachNeed.ticks(0.0));
    }

    @Test
    public void aFallFliesLongerAndAJumpUpShorter() {
        assertTrue(StepReachNeed.ticks(-10.0) > StepReachNeed.ticks(-1.0));
        assertTrue(StepReachNeed.ticks(1.0) < StepReachNeed.ticks(0.0));
        assertTrue(StepReachNeed.ticks(5.0) < 12);
    }
}
