package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class StepAheadTest {

    @Test
    public void theAimedJumpsGiveTimeBackWhileNoNewPlaceIsReached() {
        assertEquals(1.0, StepAhead.share(0L), 0.0);
        assertEquals(1.0, StepAhead.share(5_000_000_000L), 0.0);
        assertEquals(0.5, StepAhead.share(10_000_000_000L), 1.0E-9);
        assertEquals(0.25, StepAhead.share(200_000_000_000L), 0.0);
    }
}
