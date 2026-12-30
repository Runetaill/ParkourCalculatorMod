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

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class WayChainsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int[][] BLOCKS = {{0, 0, 0}, {4, 0, 0}, {8, 0, 1}, {16, -5, 0}};
    private static final int[][] AROUND = {{8, -1, 5}, {11, -2, 7}, {15, -3, 6}, {17, -4, 3}};
    private static final long NANOS = 20_000_000_000L;
    private static final double LONG = 100.0;

    private final FastWorld world = new FastWorld(-6, -10, -8, 26, 20, 20);

    private static ConstraintGoal goal() {
        List<Constraint> box = new ArrayList<Constraint>();
        box.add(Constraint.range(Constraint.Field.X, 15.7, 17.3, true, true));
        box.add(Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true));
        box.add(Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, -4.0));
        return new ConstraintGoal(box, -4.0);
    }

    private FastPlayer origin() {
        FastSimulator sim = new FastSimulator(Movement189.on(world));
        sim.setStartPosition(new Vec3dCore(0.5, 1.0, 0.5));
        sim.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        sim.setStartYaw(0.0F);
        sim.resetToStart();
        sim.player().onGround = true;
        return sim.player().copy();
    }

    private StepWays.Way way(int[] keys, float[] yaws) {
        return new StepWays.Way(keys, yaws, ModelReplay.states(new FastWorld[]{world}, 0, origin(), keys, yaws));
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
}
