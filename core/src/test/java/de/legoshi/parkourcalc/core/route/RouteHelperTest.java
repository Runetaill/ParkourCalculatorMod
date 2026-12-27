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
}
