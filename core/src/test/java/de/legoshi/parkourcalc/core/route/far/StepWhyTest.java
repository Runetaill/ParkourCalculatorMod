package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepWhyTest {

    @Test
    public void everyStretchOfTheKnownWayThatNobodyReachedIsNamedFromItsFirstPlace() {
        List<int[]> gaps = StepWhy.gaps(new boolean[]{true, false, true, true, false, false});
        assertEquals(2, gaps.size());
        assertArrayEquals(new int[]{1, 2}, gaps.get(0));
        assertArrayEquals(new int[]{4, 6}, gaps.get(1));
        assertTrue(StepWhy.gaps(new boolean[]{true, true}).isEmpty());
        assertArrayEquals(new int[]{0, 1}, StepWhy.gaps(new boolean[]{false}).get(0));
    }
}
