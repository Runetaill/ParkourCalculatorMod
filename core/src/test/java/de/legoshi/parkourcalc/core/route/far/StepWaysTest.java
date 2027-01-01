package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepWaysTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int[][] AROUND = {{0, 4}, {1, 8}, {5, 10}, {9, 8}, {12, 5}};
    private static final int[][] STRAIGHT = {{4, 1}, {8, 0}};
    private static final int FEWER = 15;
    private static final long NANOS = 20_000_000_000L;

    private static FastWorld world(boolean isStraight) {
        FastWorld world = new FastWorld(-6, -4, -8, 22, 12, 18);
        for (int x = -1; x <= 1; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int[] block : AROUND) {
            world.set(block[0], 0, block[1], STONE);
        }
        for (int[] block : isStraight ? STRAIGHT : new int[0][]) {
            world.set(block[0], 0, block[1], STONE);
        }
        world.set(12, 0, 1, STONE);
        return world;
    }

    private static ConstraintGoal goal() {
        List<Constraint> box = new ArrayList<Constraint>();
        box.add(Constraint.range(Constraint.Field.X, 11.7, 13.3, true, true));
        box.add(Constraint.range(Constraint.Field.Z, 0.7, 2.3, true, true));
        box.add(Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0));
        return new ConstraintGoal(box, 1.0);
    }

    private static FastPlayer origin(FastWorld world) {
        FastSimulator sim = new FastSimulator(Movement189.on(world));
        sim.setStartPosition(new Vec3dCore(0.5, 1.0, 0.5));
        sim.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        sim.setStartYaw(0.0F);
        sim.resetToStart();
        sim.player().onGround = true;
        return sim.player().copy();
    }

    private static StepWays.Way way(FastWorld world, int[] keys, float[] yaws) {
        return new StepWays.Way(keys, yaws, ModelReplay.states(new FastWorld[]{world}, 0, origin(world), keys, yaws));
    }

    @Test
    public void aWayOverOtherBlocksIsFound() {
        shortens((ways, shortcuts, task) -> ways.search());
    }

    @Test
    public void aWayOverOtherBlocksIsFoundByAimedJumps() {
        shortens((ways, shortcuts, task) -> shortcuts.work(task::over));
    }

    @Test
    public void twoThreadsThatSearchOneJumpInTurnKeepTheirLandings() throws InterruptedException {
        FastWorld world = world(false);
        AtomicReference<StepWays.Way> around = around(world);
        AtomicReference<Runnable> beside = new AtomicReference<Runnable>();
        long until = System.nanoTime() + NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, origin(world), goal(), 2, () -> around.get().keys.length, () -> System.nanoTime() > until, Thread::new);
        HopScenes scenes = new HopScenes();
        scenes.covers(world, around.get().states);
        StepWays ways = new StepWays(task, scenes, () -> {
            Runnable next = beside.getAndSet(null);
            if (next != null) {
                next.run();
            }
            return around.get();
        }, (keys, yaws) -> false, 1);
        ways.offers(0, origin(world), new ArrayList<int[]>(), new ArrayList<float[]>());
        List<StepArrival> line = new ArrayList<StepArrival>(new TreeMap<Integer, StepArrival>(ways.landings).values());
        StepArrival one = line.get(line.size() - 3);
        StepArrival other = new StepArrival(one.before, one.node, one.player.copy(), one.keys, one.yaws);
        StepLand.Node to = line.get(line.size() - 2).node;
        Queue<Throwable> thrown = new ConcurrentLinkedQueue<Throwable>();
        Thread second = new Thread(() -> ways.searches(job(ways, other, to), other.before));
        second.setUncaughtExceptionHandler((thread, e) -> thrown.add(e));
        beside.set(() -> {
            second.start();
            while (second.getState() != Thread.State.BLOCKED && second.isAlive()) {
                LockSupport.parkNanos(1_000_000L);
            }
        });
        ways.searches(job(ways, one, to), one.before);
        assertNull("no jump landed", beside.get());
        second.join();
        assertTrue(thrown.isEmpty());
    }

    private static StepWays.Job job(StepWays ways, StepArrival from, StepLand.Node to) {
        return new StepWays.Job(from, ways.edge(from.node, to), 6, 20, 0.6, 1.0);
    }

    private interface Search {
        void run(StepWays ways, StepShortcuts shortcuts, RouteEngine.Task task);
    }

    private static AtomicReference<StepWays.Way> around(FastWorld slow) {
        AtomicReference<StepWays.Way> best = new AtomicReference<StepWays.Way>();
        long end = System.nanoTime() + NANOS;
        RouteEngine.Task around = new RouteEngine.Task(slow, null, origin(slow), goal(), 2, () -> best.get() == null ? 0 : best.get().keys.length, () -> best.get() != null || System.nanoTime() > end, Thread::new);
        new RouteSteps().search(around, (keys, yaws) -> best.compareAndSet(null, way(slow, keys, yaws)));
        assertNotNull("no way around", best.get());
        return best;
    }

    private static void shortens(Search search) {
        AtomicReference<StepWays.Way> best = around(world(false));
        FastWorld world = world(true);
        int most = best.get().keys.length - FEWER;
        best.set(way(world, best.get().keys, best.get().yaws));
        long until = System.nanoTime() + NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, origin(world), goal(), 2, () -> best.get().keys.length, () -> best.get().keys.length <= most || System.nanoTime() > until, Thread::new);
        HopScenes scenes = new HopScenes();
        scenes.covers(world, best.get().states);
        StepWays ways = new StepWays(task, scenes, best::get, (keys, yaws) -> takes(world, best, keys, yaws), 1);
        search.run(ways, new StepShortcuts(task, ways, best::get, 1), task);
        assertTrue("still " + best.get().keys.length + " ticks, " + most + " wanted", best.get().keys.length <= most);
    }

    private static boolean takes(FastWorld world, AtomicReference<StepWays.Way> best, int[] keys, float[] yaws) {
        StepWays.Way next = way(world, keys, yaws);
        assertTrue("does not land " + Arrays.toString(keys), StepWorlds.on(next.states[keys.length], goal()));
        return best.updateAndGet(was -> keys.length < was.keys.length ? next : was) == next;
    }
}
