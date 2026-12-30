package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntSupplier;

import static org.junit.Assert.assertEquals;

public class RouteEngineTaskTest {

    @Test
    public void noHandWorksWhileTheTaskRests() {
        AtomicBoolean rests = new AtomicBoolean();
        FastWorld world = new FastWorld(0, 0, 0, 1, 1, 1);
        RouteEngine.Task task = new RouteEngine.Task(world, null, new FastPlayer(), null, 4, () -> 0, () -> false, Thread::new);
        IntSupplier before = task.awake(() -> 3);
        assertEquals(3, before.getAsInt());
        IntSupplier hands = task.resting(rests::get).awake(() -> 3);
        assertEquals(3, hands.getAsInt());
        rests.set(true);
        assertEquals(0, hands.getAsInt());
    }
}
