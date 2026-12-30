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
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WayChainsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int[][] BLOCKS = {{0, 0, 0}, {4, 0, 0}, {8, 0, 1}, {16, -5, 0}};
    private static final int[][] AROUND = {{8, -1, 5}, {11, -2, 7}, {15, -3, 6}, {17, -4, 3}};
    private static final long NANOS = 20_000_000_000L;
    private static final double LONG = 100.0;

    private final FastWorld world = new FastWorld(-18, -10, -8, 26, 20, 20);

    private static ConstraintGoal goal() {
        return goal(15.7, 17.3, -0.3, 1.3);
    }

    private static ConstraintGoal goal(double fromX, double toX, double fromZ, double toZ) {
        List<Constraint> box = new ArrayList<Constraint>();
        box.add(Constraint.range(Constraint.Field.X, fromX, toX, true, true));
        box.add(Constraint.range(Constraint.Field.Z, fromZ, toZ, true, true));
        box.add(Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, -4.0));
        return new ConstraintGoal(box, -4.0);
    }

    private FastPlayer origin() {
        return origin(0.5);
    }

    private FastPlayer origin(double x) {
        FastSimulator sim = new FastSimulator(Movement189.on(world));
        sim.setStartPosition(new Vec3dCore(x, 1.0, 0.5));
        sim.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        sim.setStartYaw(0.0F);
        sim.resetToStart();
        sim.player().onGround = true;
        return sim.player().copy();
    }

    private StepWays.Way way(int[] keys, float[] yaws) {
        return way(origin(), keys, yaws);
    }

    private StepWays.Way way(FastPlayer origin, int[] keys, float[] yaws) {
        return new StepWays.Way(keys, yaws, ModelReplay.states(new FastWorld[]{world}, 0, origin, keys, yaws));
    }

    private void blocks(int[][] blocks) {
        for (int[] block : blocks) {
            world.set(block[0], block[1], block[2], STONE);
        }
    }

    @Test
    public void aJumpThatNeedsTheSpeedOfTheJumpsBeforeItIsFoundAsOneChain() {
        blocks(AROUND);
        world.set(16, -5, 0, STONE);
        blocks(new int[][]{BLOCKS[0], BLOCKS[1]});
        AtomicReference<StepWays.Way> best = new AtomicReference<StepWays.Way>();
        long end = System.nanoTime() + NANOS;
        RouteEngine.Task around = new RouteEngine.Task(world, null, origin(), goal(), 2, () -> best.get() == null ? 0 : best.get().keys.length, () -> best.get() != null || System.nanoTime() > end, Thread::new);
        new RouteSteps().search(around, (keys, yaws) -> best.compareAndSet(null, way(keys, yaws)));
        assertNotNull("no way around", best.get());
        int known = best.get().keys.length;
        blocks(BLOCKS);
        best.set(way(best.get().keys, best.get().yaws));
        long until = System.nanoTime() + NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, origin(), goal(), 1, () -> best.get().keys.length, () -> System.nanoTime() > until, Thread::new);
        HopScenes scenes = new HopScenes();
        scenes.covers(world, best.get().states);
        RouteEngine.Found found = (keys, yaws) -> {
            StepWays.Way next = way(keys, yaws);
            assertTrue("does not land", StepWorlds.on(next.states[keys.length], goal()));
            return best.updateAndGet(was -> keys.length < was.keys.length ? next : was) == next;
        };
        StepWays ways = new StepWays(task, scenes, best::get, found, 1);
        boolean[] planned = {false};
        ways.work(() -> planned[0] || !(planned[0] = true));
        WayChains chains = new WayChains(ways, scenes, task, found);
        assertNull("no chains while the search still finds something", chains.next());
        while (best.get().keys.length == known && !task.over()) {
            chains.asks(LONG);
            WayChains.Chain chain = chains.next();
            if (chain != null) {
                chains.solves(chain);
            }
        }
        assertTrue("still " + known + " ticks", best.get().keys.length < known);
    }

    @Test
    public void aChainThatLandsWithoutJoiningGoesOnFromTheSameJump() {
        blocks(AROUND);
        blocks(new int[][]{BLOCKS[0], BLOCKS[1], BLOCKS[3], {19, -5, 1}, {22, -5, 0}, {-4, 0, 0}, {-8, 0, 0}, {-12, 0, 0}, {-16, 0, 0}});
        FastPlayer origin = origin(-15.5);
        ConstraintGoal far = goal(21.7, 23.3, -0.3, 1.3);
        AtomicReference<StepWays.Way> best = new AtomicReference<StepWays.Way>();
        long end = System.nanoTime() + NANOS;
        RouteEngine.Task around = new RouteEngine.Task(world, null, origin, far, 2, () -> best.get() == null ? 0 : best.get().keys.length, () -> best.get() != null || System.nanoTime() > end, Thread::new);
        new RouteSteps().search(around, (keys, yaws) -> best.compareAndSet(null, way(origin, keys, yaws)));
        assertNotNull("no way around", best.get());
        blocks(BLOCKS);
        best.set(way(origin, best.get().keys, best.get().yaws));
        long until = System.nanoTime() + NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, origin, far, 1, () -> best.get().keys.length, () -> System.nanoTime() > until, Thread::new);
        HopScenes scenes = new HopScenes();
        scenes.covers(world, best.get().states);
        RouteEngine.Found refuses = (keys, yaws) -> false;
        StepWays ways = new StepWays(task, scenes, best::get, refuses, 1);
        boolean[] planned = {false};
        ways.work(() -> planned[0] || !(planned[0] = true));
        WayChains chains = new WayChains(ways, scenes, task, refuses);
        List<WayChains.Chain> solved = new ArrayList<WayChains.Chain>();
        WayChains.Chain on = null;
        while (on == null && !task.over()) {
            chains.asks(LONG);
            WayChains.Chain chain = chains.next();
            if (chain != null && chain.later > 0) {
                on = chain;
            } else if (chain != null) {
                chains.solves(chain);
                solved.add(chain);
            }
        }
        assertNotNull("no chain goes on", on);
        WayChains.Chain next = on;
        assertTrue("goes on from another jump", solved.stream().anyMatch(chain -> next.root == chain.root));
    }

    @Test
    public void aChainThatJustMissesTheKnownRowsIsAskedOverTheBlocksBesideItsOwn() {
        blocks(AROUND);
        blocks(new int[][]{BLOCKS[0], BLOCKS[1], BLOCKS[3]});
        AtomicReference<StepWays.Way> best = new AtomicReference<StepWays.Way>();
        long end = System.nanoTime() + NANOS;
        RouteEngine.Task around = new RouteEngine.Task(world, null, origin(), goal(), 2, () -> best.get() == null ? 0 : best.get().keys.length, () -> best.get() != null || System.nanoTime() > end, Thread::new);
        new RouteSteps().search(around, (keys, yaws) -> best.compareAndSet(null, way(keys, yaws)));
        assertNotNull("no way around", best.get());
        blocks(BLOCKS);
        world.set(8, 0, -1, STONE);
        best.set(way(best.get().keys, best.get().yaws));
        long until = System.nanoTime() + NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, origin(), goal(), 1, () -> best.get().keys.length, () -> System.nanoTime() > until, Thread::new);
        HopScenes scenes = new HopScenes();
        scenes.covers(world, best.get().states);
        RouteEngine.Found refuses = (keys, yaws) -> false;
        StepWays ways = new StepWays(task, scenes, best::get, refuses, 1);
        boolean[] planned = {false};
        ways.work(() -> planned[0] || !(planned[0] = true));
        WayChains chains = new WayChains(ways, scenes, task, refuses);
        WayChains.Chain missed = null;
        while ((missed == null || missed.nodes.size() < 3) && !task.over()) {
            chains.asks(LONG);
            missed = chains.next();
        }
        assertNotNull("no chain", missed);
        WayChains.Chain chain = missed;
        chains.swaps(chain);
        boolean beside = false;
        for (int i = 0; i < 40 && !beside; i++) {
            chains.asks(LONG);
            WayChains.Chain next = chains.next();
            beside = next != null && next.isSwapped && next.root == chain.root && next.most == chain.most
                    && IntStream.range(0, next.nodes.size()).filter(at -> next.nodes.get(at) != chain.nodes.get(at)).count() == 1;
        }
        assertTrue("no block beside is asked", beside);
    }

    @Test
    public void withNothingElseLeftTheKnownWayIsAskedOneTickFaster() {
        blocks(BLOCKS);
        AtomicReference<StepWays.Way> best = new AtomicReference<StepWays.Way>();
        long end = System.nanoTime() + NANOS;
        RouteEngine.Task first = new RouteEngine.Task(world, null, origin(), goal(), 2, () -> best.get() == null ? 0 : best.get().keys.length, () -> best.get() != null || System.nanoTime() > end, Thread::new);
        new RouteSteps().search(first, (keys, yaws) -> best.compareAndSet(null, way(keys, yaws)));
        assertNotNull("no way", best.get());
        long until = System.nanoTime() + NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, origin(), goal(), 1, () -> best.get().keys.length, () -> System.nanoTime() > until, Thread::new);
        HopScenes scenes = new HopScenes();
        scenes.covers(world, best.get().states);
        RouteEngine.Found refuses = (keys, yaws) -> false;
        StepWays ways = new StepWays(task, scenes, best::get, refuses, 1);
        boolean[] planned = {false};
        ways.work(() -> planned[0] || !(planned[0] = true));
        WayChains chains = new WayChains(ways, scenes, task, refuses);
        boolean faster = false;
        while (!faster && !task.over()) {
            chains.asks(LONG);
            WayChains.Chain chain = chains.next();
            StepLand.Node last = chain == null ? null : chain.nodes.get(chain.nodes.size() - 1);
            faster = chain != null && chain.root.tick == 0 && chain.nodes.stream().skip(1).allMatch(node -> node.aim || ways.line.containsKey(node))
                    && chain.most == (last.aim ? best.get().keys.length : ways.line.get(last)) - 1;
        }
        assertTrue("the known way is not asked", faster);
    }

    @Test
    public void aChainThatRanOutOfTimeIsAskedOnceMoreWithMoreTime() {
        blocks(BLOCKS);
        AtomicReference<StepWays.Way> best = new AtomicReference<StepWays.Way>();
        long end = System.nanoTime() + NANOS;
        RouteEngine.Task first = new RouteEngine.Task(world, null, origin(), goal(), 2, () -> best.get() == null ? 0 : best.get().keys.length, () -> best.get() != null || System.nanoTime() > end, Thread::new);
        new RouteSteps().search(first, (keys, yaws) -> best.compareAndSet(null, way(keys, yaws)));
        assertNotNull("no way", best.get());
        long until = System.nanoTime() + NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, origin(), goal(), 1, () -> best.get().keys.length, () -> System.nanoTime() > until, Thread::new);
        HopScenes scenes = new HopScenes();
        scenes.covers(world, best.get().states);
        RouteEngine.Found refuses = (keys, yaws) -> false;
        StepWays ways = new StepWays(task, scenes, best::get, refuses, 1);
        boolean[] planned = {false};
        ways.work(() -> planned[0] || !(planned[0] = true));
        WayChains chains = new WayChains(ways, scenes, task, refuses);
        WayChains.Chain chain = null;
        while (chain == null && !task.over()) {
            chains.asks(LONG);
            chain = chains.next();
        }
        assertNotNull("no chain", chain);
        chains.misses(chain, true);
        assertEquals("asked again", 1, again(chains, chain));
        chains.misses(chain, false);
        assertEquals("asked again without need", 0, again(chains, chain));
    }

    private static int again(WayChains chains, WayChains.Chain chain) {
        int out = 0;
        for (int i = 0; i < 60; i++) {
            chains.asks(LONG);
            WayChains.Chain next = chains.next();
            if (next != null && next.root == chain.root && next.nodes.equals(chain.nodes) && next.most == chain.most) {
                assertTrue("not longer", next.seconds() > chain.seconds());
                chains.misses(next, true);
                out++;
            }
        }
        return out;
    }
}
