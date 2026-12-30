package de.legoshi.parkourcalc.core.route.hop;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HopCrowdTest {

    private final HopCrowd crowd = new HopCrowd(1_000L);

    @Test
    public void onlyTheLargeSearchesEndWhenAllTogetherHoldTooMuch() {
        HopCrowd.Member large = running();
        HopCrowd.Member small = running();
        assertFalse(large.isTooLarge(900L));
        assertFalse(small.isTooLarge(50L));
        assertFalse(small.isTooLarge(200L));
        assertTrue(large.isTooLarge(900L));
        assertFalse(large.isTooLarge(0L));
        assertFalse(small.isTooLarge(900L));
    }

    @Test
    public void aSearchThatEndedNoLongerCounts() {
        HopCrowd.Member first = running();
        HopCrowd.Member second = running();
        first.isTooLarge(900L);
        first.runs(false);
        assertFalse(second.isTooLarge(900L));
        assertFalse(first.isTooLarge(5_000L));
        assertFalse(second.isTooLarge(900L));
    }

    private HopCrowd.Member running() {
        HopCrowd.Member out = crowd.joins();
        out.runs(true);
        return out;
    }
}
