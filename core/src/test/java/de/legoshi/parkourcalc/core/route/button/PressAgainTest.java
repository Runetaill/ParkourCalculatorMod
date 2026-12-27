package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.Assert.assertTrue;

public class PressAgainTest {

    private static final int LIMIT = 220;
    private static final int CLIMB = 40;
    private static final long MOST_NANOS = 5_000_000_000L;

    @Test
    public void aReachedTrapdoorIsGoneOnFromBeforeThereIsARoute() throws InterruptedException {
        FastWorld world = new FastWorld(-5, -5, -5, 5, 5, 5);
        FastWorld[] worlds = new FastWorld[LIMIT + 1];
        Arrays.fill(worlds, world);
        FastPlayer origin = new FastPlayer();
        RouteGoal goal = new NearGoal(5.0, 0.0, 5.0, 0.1);
        PressWay start = new PressWay(origin, worlds);
        PressWay climbed = start.walk(new int[CLIMB], new float[CLIMB]);
        List<PressWay> tried = new CopyOnWriteArrayList<PressWay>();
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, worlds, origin, goal, 1, () -> 0, () -> false, Thread::new);
        PressAgain again = new PressAgain(task, start, () -> null, () -> LIMIT, (way, bySince) -> {
            tried.add(way);
            return new PressTimes(way, goal, Collections.<PressedBlocks>emptyList(), () -> LIMIT, bySince, whole -> false);
        }, null, (at, player) -> Collections.<PressedBlocks>emptyList());
        again.adds(climbed);
        again.work(1, () -> tried.contains(climbed) || System.nanoTime() > until);
        assertTrue(tried.contains(climbed));
    }
}
