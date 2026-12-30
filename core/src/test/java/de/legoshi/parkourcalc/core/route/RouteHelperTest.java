package de.legoshi.parkourcalc.core.route;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteHelperTest {

    @Test
    public void startsWithTheLeastMemoryWhenHardlyAnyIsFree() {
        assertEquals(900L, RouteHelper.memory(32, 32_600L, 300L, 5_000L));
        assertEquals(800L, RouteHelper.memory(8, 4_000L, 300L, 0L));
        assertEquals(512L, RouteHelper.memory(2, 2_000L, 300L, 0L));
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
