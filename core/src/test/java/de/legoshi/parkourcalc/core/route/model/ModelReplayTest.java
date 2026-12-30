package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

public class ModelReplayTest {

    private final FastWorld shut = new FastWorld(0, 0, 0, 1, 1, 1);
    private final FastWorld open = new FastWorld(0, 0, 0, 1, 1, 1);
    private final FastWorld[] worlds = {shut, shut, shut, open, open, shut};

    @Test
    public void onlyTheTicksThatCanBeReachedCount() {
        assertArrayEquals(new FastWorld[]{shut}, ModelReplay.until(worlds, 2));
        assertArrayEquals(new FastWorld[]{shut, shut, shut, open}, ModelReplay.until(worlds, 4));
        assertSame(worlds, ModelReplay.until(worlds, 9));
    }

    @Test
    public void aStretchIsSteadyWhenNoBlockChangesInIt() {
        assertSame(shut, ModelReplay.steady(worlds, 0, 2));
        assertNull(ModelReplay.steady(worlds, 0, 3));
        assertSame(open, ModelReplay.steady(worlds, 3, 4));
        assertSame(shut, ModelReplay.steady(worlds, 5, 90));
    }

    @Test
    public void aStretchLooksTheSameAtAnotherTickOnlyWithTheSameChanges() {
        assertEquals(ModelReplay.seen(worlds, 0, 1), ModelReplay.seen(worlds, 1, 2));
        assertNotEquals(ModelReplay.seen(worlds, 0, 3), ModelReplay.seen(worlds, 1, 3));
    }
}
