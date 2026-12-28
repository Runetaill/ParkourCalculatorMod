package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepDartsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int[][] BLOCKS = {{0, 0, 0}, {4, 0, 0}, {7, 1, 2}, {7, 1, 6}, {4, 0, 9}, {1, 1, 9}};
    private static final long MOST_NANOS = 20_000_000_000L;
    private static final long SLICE_NANOS = 1_000_000L;

    @Test(timeout = 60000)
    public void aimedJumpsReachTheGoalAndGetShorter() {
        Course course = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        course.darts.run(1L, () -> course.sizes.size() >= 2 || System.nanoTime() > until);
        assertFalse(course.sizes.isEmpty());
        assertTrue(course.sizes.get(course.sizes.size() - 1) < course.sizes.get(0));
    }

    @Test(timeout = 60000)
    public void shortTurnsGoOnWhereTheLastOneStopped() {
        Course course = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        for (long seed = 1L; course.sizes.isEmpty() && System.nanoTime() < until; seed++) {
            long slice = System.nanoTime() + SLICE_NANOS;
            course.darts.run(seed, () -> System.nanoTime() > slice, () -> !course.sizes.isEmpty() || System.nanoTime() > until);
        }
        assertFalse(course.sizes.isEmpty());
    }

    @Test(timeout = 60000)
    public void aimedJumpsGoOnFromALandingTheyAreTold() {
        Course other = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        other.darts.run(1L, () -> !other.sizes.isEmpty() || System.nanoTime() > until);
        Course course = new Course();
        StepArrival told = course.copies(other.last);
        course.darts.hears(told);
        course.darts.run(1L, () -> course.goesThrough(told) || System.nanoTime() > until);
        assertTrue(course.goesThrough(told));
    }

    private static final class Course implements StepDarts.Taker {
        private final FastWorld world = new FastWorld(-20, -10, -20, 40, 30, 40);
        private final FastPlayer start = new FastPlayer();
        private final RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 0.7, 2.3, true, true), Constraint.range(Constraint.Field.Z, 8.7, 10.3, true, true)), 2.0);
        private final List<Integer> sizes = new ArrayList<Integer>();
        private final StepDarts darts;
        private final StepLand land;
        private final List<StepArrival> lasts = new ArrayList<StepArrival>();
        private StepArrival last;

        private Course() {
            for (int[] at : BLOCKS) {
                world.set(at[0], at[1], at[2], STONE);
            }
            new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
            start.onGround = true;
            land = new StepLand(world, null, start, goal.region(), () -> false);
            darts = new StepDarts(new FastWorld[]{world}, start, goal, land, new StepMap(land, goal.region()), this);
        }

        private StepArrival copies(StepArrival at) {
            StepLand.Node node = land.nodes.get(at.node.id);
            return at.before == null ? new StepArrival(node, at.player) : new StepArrival(copies(at.before), node, at.player, at.keys, at.yaws);
        }

        private boolean goesThrough(StepArrival told) {
            return lasts.contains(told);
        }

        @Override
        public void takes(StepArrival arrival) {
            for (StepArrival at = arrival; at != null; at = at.before) {
                lasts.add(at);
            }
        }

        @Override
        public void ends(StepArrival from, int[] keys, float[] yaws) {
            StepArrival whole = new StepArrival(from, from.node, from.player, keys, yaws);
            assertTrue(reaches(world, start, goal, whole.allKeys(), whole.allYaws()));
            sizes.add(whole.tick);
            last = from;
            takes(from);
        }
    }

    private static boolean reaches(FastWorld world, FastPlayer start, RouteGoal goal, int[] keys, float[] yaws) {
        FastPlayer p = start.copy();
        Movement189 movement = Movement189.on(world);
        for (int t = 0; t < keys.length; t++) {
            p.yaw = yaws[t];
            movement.tick(p, keys[t]);
        }
        return GoalReach.of(goal).reached(p);
    }
}
