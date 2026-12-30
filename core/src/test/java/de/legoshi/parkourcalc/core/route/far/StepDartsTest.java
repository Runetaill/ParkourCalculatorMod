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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepDartsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int[][] BLOCKS = {{0, 0, 0}, {4, 0, 0}, {7, 1, 2}, {7, 1, 6}, {4, 0, 9}};
    private static final long MOST_NANOS = 20_000_000_000L;
    private static final long SLICE_NANOS = 1_000_000L;
    private static final int WAITS = 400;
    private static final long COURSE_NANOS = 1_000_000_000L;

    @Test(timeout = 60000)
    public void aimedJumpsReachTheGoalAndGetShorter() {
        Course course = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        course.darts.run(1L, () -> course.sizes.size() >= 2 || System.nanoTime() > until);
        assertFalse(course.sizes.isEmpty());
        assertTrue(course.sizes.get(course.sizes.size() - 1) < course.sizes.get(0));
    }

    @Test(timeout = 60000)
    public void nearMissesAreRepairedOnlyOnceNothingComesNearerForAWhile() {
        long until = System.nanoTime() + MOST_NANOS;
        Course shut = new Course(1, 1, true);
        shut.darts.run(1L, () -> shut.darts.quiet > StepDarts.QUIET / 2 || System.nanoTime() > until);
        assertTrue(shut.darts.quiet > StepDarts.QUIET / 2);
        assertFalse(shut.repairs(shut.played));
        shut.darts.run(2L, () -> shut.darts.quiet > 2 * StepDarts.QUIET || System.nanoTime() > until);
        assertTrue(shut.repairs(shut.played));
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

    @Test(timeout = 60000)
    public void aimedJumpsGoOnFromLandingsTheyAreToldTogether() {
        Course other = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        other.darts.run(1L, () -> !other.sizes.isEmpty() || System.nanoTime() > until);
        Course course = new Course();
        List<StepArrival> told = new ArrayList<StepArrival>();
        for (StepArrival at = course.copies(other.last); at.before != null; at = at.before) {
            told.add(0, at);
        }
        course.darts.hears(told);
        assertTrue(told.stream().allMatch(at -> at.held != null));
        course.darts.run(1L, () -> course.goesThrough(told.get(told.size() - 1)) || System.nanoTime() > until);
        assertTrue(course.goesThrough(told.get(told.size() - 1)));
    }

    @Test(timeout = 60000)
    public void aLandingBehindAPlaceNothingIsThrownFromIsStillHeard() {
        Course other = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        other.darts.run(1L, () -> !other.sizes.isEmpty() || System.nanoTime() > until);
        Course course = new Course();
        StepArrival told = course.copies(other.last);
        course.map.known(told.before.node).clear();
        StepDarts darts = new StepDarts(new FastWorld[]{course.world}, course.start, course.goal, course.land, course.map, course);
        assertTrue(told.before.before != null);
        assertTrue(darts.hears(told) != null);
    }

    @Test(timeout = 60000)
    public void aRouteThroughAPlaceNothingIsThrownFromCanBeShortened() {
        Course other = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        other.darts.run(1L, () -> !other.sizes.isEmpty() || System.nanoTime() > until);
        Course course = new Course();
        StepArrival told = course.copies(other.last);
        course.map.known(told.before.node).clear();
        StepDarts darts = new StepDarts(new FastWorld[]{course.world}, course.start, course.goal, course.land, course.map, new StepDarts.Taker() {
            @Override
            public void takes(StepArrival arrival) {
            }

            @Override
            public void ends(StepArrival from, int[] keys, float[] yaws) {
            }
        });
        StepDarts.Held held = darts.hears(told);
        darts.ends(held, held.by, new int[1], new float[1]);
        for (long seed = 1L; seed < 200L; seed++) {
            int[] rounds = {0};
            darts.run(seed, () -> rounds[0]++ > 2);
        }
    }

    @Test(timeout = 60000)
    public void nearMissesAfterAClickAreRepairedInTheWorldTheClickLeft() {
        long until = System.nanoTime() + MOST_NANOS;
        Course open = new Course(-1, 0, false);
        open.darts.run(1L, () -> !open.sizes.isEmpty() || System.nanoTime() > until);
        boolean repaired = false;
        for (long seed = 1L; !repaired && System.nanoTime() < until; seed++) {
            Course shut = new Course(-1, 0, true);
            StepArrival told = shut.copies(open.last);
            told.worlds = new StepWorlds(open.world, null, told.tick);
            shut.darts.hears(told);
            long slice = System.nanoTime() + COURSE_NANOS;
            shut.darts.run(seed, () -> !shut.sizes.isEmpty() || System.nanoTime() > slice);
            repaired = !shut.sizes.isEmpty() && shut.repairs(open.world);
        }
        assertTrue(repaired);
    }

    @Test(timeout = 60000)
    public void aRepairedWayThatFliesPastABlockIsNotNotedAsLandedOnIt() {
        Course other = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        other.darts.run(1L, () -> !other.sizes.isEmpty() || System.nanoTime() > until);
        Course course = new Course();
        StepDarts.Held end = course.darts.hears(course.copies(other.last));
        StepDarts.Held leg = end.before;
        int[] keys = StepShortcuts.joined(leg.at.keys, end.at.keys);
        float[] yaws = StepShortcuts.joined(leg.at.yaws, end.at.yaws);
        assertTrue(course.darts.joins(leg.before, Arrays.asList(leg), end.by, keys, yaws, new int[]{leg.at.keys.length - 1}));
        assertEquals(end.at.tick, course.lasts.get(0).tick);
        assertTrue(course.lasts.stream().allMatch(at -> at.player.onGround));
    }

    @Test(timeout = 60000)
    public void aRepairedWayThatLandsOnAnotherBlockIsNotedOnThatBlock() {
        Course other = new Course();
        long until = System.nanoTime() + MOST_NANOS;
        other.darts.run(1L, () -> !other.sizes.isEmpty() || System.nanoTime() > until);
        Course course = new Course();
        StepDarts.Held end = course.darts.hears(course.copies(other.last));
        StepDarts.Held leg = end.before;
        int[] keys = StepShortcuts.joined(leg.at.keys, end.at.keys);
        float[] yaws = StepShortcuts.joined(leg.at.yaws, end.at.yaws);
        assertTrue(course.darts.joins(leg.before, Arrays.asList(end), end.by, keys, yaws, new int[]{leg.at.keys.length}));
        assertTrue(course.lasts.stream().anyMatch(at -> at.tick == leg.at.tick && at.node == leg.at.node));
        assertTrue(course.lasts.stream().noneMatch(at -> at.tick == leg.at.tick && at.node == end.at.node));
    }

    @Test(timeout = 60000)
    public void aPlaceWhoseOnlyJumpOnNeverComesNearIsRankedFartherFromTheGoal() {
        long until = System.nanoTime() + MOST_NANOS;
        Course open = new Course(-1, 0, false);
        open.darts.run(1L, () -> !open.sizes.isEmpty() || System.nanoTime() > until);
        Course shut = new Course(-1, 0, true);
        StepDarts.Place end = shut.darts.hears(shut.copies(open.last)).place;
        assertEquals(0.0, end.extra, 0.0);
        shut.darts.run(1L, () -> end.extra > 0.0 || System.nanoTime() > until);
        assertTrue(shut.sizes.isEmpty());
        assertTrue(end.extra > 10.0);
        assertEquals(0.0, open.darts.hears(open.last).place.extra, 0.0);
    }

    @Test(timeout = 60000)
    public void thePlacesForgetTheirManyArrivalsWhenTheMemoryIsFullAndGoOn() {
        long until = System.nanoTime() + MOST_NANOS;
        Course open = new Course(-1, 0, false);
        open.darts.run(1L, () -> !open.sizes.isEmpty() || System.nanoTime() > until);
        Course shut = new Course(-1, 0, true);
        StepDarts.Place end = shut.darts.hears(shut.copies(open.last)).place;
        shut.darts.run(1L, () -> end.kept.count() > 0 || System.nanoTime() > until);
        assertTrue(end.kept.count() > 0);
        shut.darts.eases();
        assertEquals(0, end.kept.count());
        shut.darts.run(2L, () -> end.kept.count() > 0 || System.nanoTime() > until);
        assertTrue(end.kept.count() > 0);
    }

    @Test(timeout = 60000)
    public void aSlimeIsRankedByTheJumpsItsArrivalsHaveTheBounceFor() {
        FastWorld open = new FastWorld(-20, -10, -20, 40, 30, 40);
        for (int[] at : new int[][]{{0, 3, 0}, {0, 4, 3}, {3, 5, 3}, {6, 4, 0}, {3, 0, -5}, {6, 1, -6}, {8, 2, -4}, {9, 3, 0}}) {
            open.set(at[0], at[1], at[2], STONE);
        }
        open.set(3, 0, 0, SLIME);
        FastPlayer start = new FastPlayer();
        new Movement189(open).setPosition(start, 0.5, 4.0, 0.5);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 8.7, 10.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 4.0);
        StepLand land = new StepLand(open, null, start, goal.region(), () -> false);
        FastWorld shut = open.copy();
        for (int y = 1; y < 12; y++) {
            for (int at = -3; at < 12; at++) {
                shut.set(at, y, -1, STONE);
                shut.set(at, y, 2, STONE);
            }
        }
        List<StepArrival> landed = new ArrayList<StepArrival>();
        StepDarts darts = new StepDarts(new FastWorld[]{shut}, start, goal, land, new StepMap(land, goal.region()), new StepDarts.Taker() {
            @Override
            public void takes(StepArrival arrival) {
                landed.add(arrival);
            }

            @Override
            public void ends(StepArrival from, int[] keys, float[] yaws) {
            }
        });
        long until = System.nanoTime() + MOST_NANOS;
        darts.run(1L, () -> !landed.isEmpty() || System.nanoTime() > until);
        StepArrival slime = landed.get(0);
        assertTrue(slime.player.motionY > 0.0);
        StepDarts.Place place = darts.hears(slime).place;
        darts.run(2L, () -> place.extra > 10.0 || darts.quiet > 5 * StepDarts.QUIET || System.nanoTime() > until);
        assertTrue(place.extra > 10.0);
    }

    @Test
    public void aFailedJumpOfTheStepSearchDoesNotMoveThePlacesApart() {
        Course course = new Course();
        double before = course.map.left(course.land.start);
        for (StepLand.Node node : course.land.nodes) {
            for (StepMap.Step step : course.map.known(node)) {
                step.misses(0, 0, 0.0);
                step.spends(MOST_NANOS);
            }
        }
        course.map.respread();
        assertTrue(course.map.left(course.land.start) > before + 100.0);
        StepDarts darts = new StepDarts(new FastWorld[]{course.world}, course.start, course.goal, course.land, course.map, course);
        assertEquals(before, darts.hears(new StepArrival(course.land.start, course.start)).left, 1.0e-9);
    }

    @Test(timeout = 60000)
    public void aLateArrivalNearTheGoalComesBeforeTheStart() {
        long until = System.nanoTime() + MOST_NANOS;
        Course other = new Course();
        other.darts.run(1L, () -> !other.sizes.isEmpty() || System.nanoTime() > until);
        Course course = new Course();
        StepArrival late = course.waits(other.last);
        course.darts.hears(late);
        course.darts.run(1L, () -> !course.sizes.isEmpty() || System.nanoTime() > until);
        assertTrue(late.tick > WAITS);
        assertTrue(course.sizes.get(0) > late.tick);
    }

    @Test
    public void aSlimeIsOnlyAsNearToTheGoalAsItsBounceIsStrong() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 29, 0, STONE);
        world.set(0, 5, 3, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 9, 0, STONE);
        FastPlayer start = new FastPlayer();
        Movement189 movement = new Movement189(world);
        movement.setPosition(start, 0.5, 30.0, 0.5);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 5.7, 7.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 10.0);
        StepLand land = new StepLand(world, null, start, goal.region(), () -> false);
        StepDarts darts = new StepDarts(new FastWorld[]{world}, start, goal, land, new StepMap(land, goal.region()), new Course());
        StepArrival begins = new StepArrival(land.start, start);
        StepLand.Node slime = land.nodes.stream().filter(node -> node.slime).findFirst().get();
        assertTrue(darts.hears(new StepArrival(begins, slime, springs(movement, 1.8), new int[30], new float[30])).left < 100.0);
        assertTrue(darts.hears(new StepArrival(begins, slime, springs(movement, 0.6), new int[20], new float[20])).left > 100.0);
    }

    private static FastPlayer springs(Movement189 movement, double speed) {
        FastPlayer out = new FastPlayer();
        movement.setPosition(out, 3.5, 1.0, 0.5);
        out.onGround = true;
        out.motionY = speed;
        return out;
    }

    private static final class Course implements StepDarts.Taker {
        private final FastWorld world = new FastWorld(-20, -10, -20, 40, 30, 40);
        private final FastPlayer start = new FastPlayer();
        private final RouteGoal goal;
        private final List<Integer> sizes = new ArrayList<Integer>();
        private final FastWorld played;
        private final StepDarts darts;
        private final StepLand land;
        private final StepMap map;
        private final List<StepArrival> lasts = new ArrayList<StepArrival>();
        private StepArrival last;

        private Course() {
            this(1, 1, false);
        }

        private Course(int last, int height, boolean shut) {
            goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, last - 0.3, last + 1.3, true, true), Constraint.range(Constraint.Field.Z, 8.7, 10.3, true, true)), height + 1.0);
            for (int[] at : BLOCKS) {
                world.set(at[0], at[1], at[2], STONE);
            }
            world.set(last, height, 9, STONE);
            new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
            start.onGround = true;
            land = new StepLand(world, null, start, goal.region(), () -> false);
            map = new StepMap(land, goal.region());
            played = shut ? world.copy() : world;
            for (int y = 1; shut && y < 6; y++) {
                for (int z = 7; z < 12; z++) {
                    played.set(2, y, z, STONE);
                }
            }
            darts = new StepDarts(new FastWorld[]{played}, start, goal, land, map, this);
        }

        private StepArrival copies(StepArrival at) {
            StepLand.Node node = land.nodes.get(at.node.id);
            return at.before == null ? new StepArrival(node, at.player) : new StepArrival(copies(at.before), node, at.player, at.keys, at.yaws);
        }

        private StepArrival waits(StepArrival at) {
            if (at.before == null) {
                return new StepArrival(land.nodes.get(at.node.id), at.player);
            }
            StepArrival before = waits(at.before);
            int rests = at.before.before == null ? WAITS : 0;
            int[] keys = new int[rests + at.keys.length];
            float[] yaws = new float[keys.length];
            System.arraycopy(at.keys, 0, keys, rests, at.keys.length);
            System.arraycopy(at.yaws, 0, yaws, rests, at.yaws.length);
            return new StepArrival(before, land.nodes.get(at.node.id), new StepWorlds(world, null, 0).plays(before, keys, yaws), keys, yaws);
        }

        private boolean goesThrough(StepArrival told) {
            return lasts.contains(told);
        }

        private boolean repairs(FastWorld clicked) {
            return darts.desks.stream().anyMatch(desk -> desk.containsKey(clicked));
        }

        private boolean replays(StepArrival at) {
            StepWorlds worlds = at.before.worlds == null ? new StepWorlds(played, null, 0) : at.before.worlds;
            FastPlayer end = worlds.plays(at.before, at.keys, at.yaws);
            return end.posX == at.player.posX && end.posY == at.player.posY && end.posZ == at.player.posZ;
        }

        @Override
        public void takes(StepArrival arrival) {
            assertTrue(arrival.before == null || replays(arrival));
            for (StepArrival at = arrival; at != null; at = at.before) {
                lasts.add(at);
            }
        }

        @Override
        public void ends(StepArrival from, int[] keys, float[] yaws) {
            StepArrival whole = new StepArrival(from, from.node, from.player, keys, yaws);
            assertTrue(from.worlds != null || reaches(world, start, goal, whole.allKeys(), whole.allYaws()));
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
