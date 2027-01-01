package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteWildTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long LOOKS_NANOS = 100_000_000L;
    private static final int TICKS = 12;

    @Test
    public void aWayThatCanNotGetShorterAnyMoreEndsQuietly() {
        FastWorld world = new FastWorld(-20, -5, -20, 40, 20, 40);
        for (int x = -20; x < 20; x++) {
            for (int z = -20; z < 20; z++) {
                world.set(x, -1, z, STONE);
            }
        }
        FastWorld[] worlds = {world};
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, 0.5, 0.0, 0.5);
        start.onGround = true;
        int[] keys = new int[TICKS];
        Arrays.fill(keys, FastMovement.W | FastMovement.SPRINT);
        float[] yaws = new float[TICKS];
        FastPlayer end = ModelReplay.states(worlds, 0, start, keys, yaws)[TICKS];
        AtomicInteger best = new AtomicInteger();
        long[] until = new long[1];
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, new NearGoal(end.posX, end.posY, end.posZ, 0.01), 1, best::get, () -> System.nanoTime() > until[0], Thread::new);
        RouteWild wild = new RouteWild(keys, yaws, 7L);
        for (int most : new int[]{TICKS, 2, 1, 0, -3}) {
            best.set(most);
            until[0] = System.nanoTime() + LOOKS_NANOS;
            wild.search(task, (k, y) -> {
                assertEquals(k.length, y.length);
                assertTrue(k.length > 0);
                return false;
            });
        }
    }
}
