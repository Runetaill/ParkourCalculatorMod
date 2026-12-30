package de.legoshi.parkourcalc.core.route;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RouteHelperTest {

    @Test
    public void aSmallProcessOnlyStartsWhenTheGameHasLessRoom() {
        assertFalse(RouteHelper.isWorthIt(598L, 4_900L));
        assertTrue(RouteHelper.isWorthIt(900L, 4_900L));
        assertTrue(RouteHelper.isWorthIt(700L, 500L));
        assertFalse(RouteHelper.isWorthIt(400L, 300L));
    }

    @Test
    public void takesHalfOfManyCoresWhenThereIsMemory() {
        assertEquals(16, RouteHelper.threads(8, 32, Long.MAX_VALUE));
        assertEquals(12, RouteHelper.threads(8, 24, Long.MAX_VALUE));
        assertEquals(8, RouteHelper.threads(8, 12, Long.MAX_VALUE));
        assertEquals(8, RouteHelper.threads(8, 32, 0L));
    }

    @Test
    public void takesMoreMemoryOnlyWhenPlentyIsFree() {
        assertEquals(5_000L, RouteHelper.memory(32, 32_600L, 22_000L, 5_000L));
        assertEquals(4_000L, RouteHelper.memory(32, 32_600L, 12_000L, 5_000L));
        assertEquals(2_500L, RouteHelper.memory(32, 32_600L, 7_000L, 5_000L));
        assertEquals(1_500L, RouteHelper.memory(32, 32_600L, 3_000L, 5_000L));
        assertEquals(3_200L, RouteHelper.memory(16, 16_000L, 12_800L, 5_000L));
    }

    @Test
    public void deadMemoryIsLookedForWithNearlyAllCleaningThreads() {
        assertEquals(12, RouteHelper.cleaners(32));
        assertEquals(10, RouteHelper.lookers(32));
        assertEquals(4, RouteHelper.cleaners(8));
        assertEquals(3, RouteHelper.lookers(8));
        for (int cores = 1; cores <= 64; cores++) {
            assertTrue(RouteHelper.lookers(cores) >= 1 && RouteHelper.lookers(cores) <= RouteHelper.cleaners(cores));
        }
    }

    @Test
    public void staysUnderTheLimitFromThePreferences() {
        assertEquals(4_000L, RouteHelper.memory(32, 32_600L, 22_000L, 4_000L));
        assertEquals(2_500L, RouteHelper.memory(32, 32_600L, 22_000L, 2_500L));
    }

    @Test
    public void takesTheUsualMemoryAfterAFailedStartOrWithFewCores() {
        assertEquals(2_500L, RouteHelper.memory(32, 32_600L, 22_000L, 0L));
        assertEquals(RouteHelper.memory(12, 32_600L, 22_000L, 0L), RouteHelper.memory(12, 32_600L, 22_000L, 5_000L));
    }
}
